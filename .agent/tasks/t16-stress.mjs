// Node 24+, no third-party packages. Use only with t16-environment.ps1's disposable service.
import fs from 'node:fs';
import path from 'node:path';
import os from 'node:os';
import {performance, monitorEventLoopDelay} from 'node:perf_hooks';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
const exec=promisify(execFile), root=path.resolve('apps/SE-form-backend/target/t16-runtime');
const phase=process.argv[2], base='http://127.0.0.1:18096';
if (!['prepare','soak','recovery','finish'].includes(phase)) throw Error('Use prepare, soak, recovery or finish, in order.');
const output=path.join(root,'output'); fs.mkdirSync(output,{recursive:true});
if(fs.existsSync(path.join(output,`${phase}-results.json`)))throw Error('Phase evidence already exists; do not overwrite a prior run.');
const preceding={soak:'prepare',recovery:'soak',finish:'recovery'}[phase];
if(preceding && !JSON.parse(fs.readFileSync(path.join(output,`${preceding}-results.json`))).passed)throw Error('Previous phase did not pass.');
const wait=ms=>new Promise(r=>setTimeout(r,ms));
const id=i=>`116502${String(i).padStart(3,'0')}`, presenter=i=>`11655200${i}`;
const initialPassword='000000', fixturePassword=i=>`t16-synthetic-reviewer-${i}`;
const records=[],assertions=[],samples=[],bursts=[], tokens=new Map(),acknowledged=new Map();
const sessionFile=path.join(root,'sessions.local.json');
if (fs.existsSync(sessionFile)) for(const [k,v] of Object.entries(JSON.parse(fs.readFileSync(sessionFile)))) tokens.set(k,v);
let inflight=0, peakInflight=0, monitoring=true, sampleBusy=false, sampler;
const delay=monitorEventLoopDelay({resolution:20}); delay.enable();
const started=new Date().toISOString(), startTime=performance.now(), startCpu=process.cpuUsage();
function check(value,label){assertions.push({label,passed:!!value});if(!value) throw Error(label);}
async function request(group,method,route,body,actor='admin',expected=200){
 const begin=performance.now(); inflight++; peakInflight=Math.max(inflight,peakInflight);
 let status=0,data,error;
 try{
  const headers={}; if(tokens.has(actor)) headers.Authorization=`Bearer ${tokens.get(actor)}`;
  if(body!==undefined && !(body instanceof FormData)) headers['Content-Type']='application/json';
  const response=await fetch(base+route,{method,headers,body:body===undefined?undefined:body instanceof FormData?body:JSON.stringify(body),signal:AbortSignal.timeout(group==='setup'?120000:30000)});
  status=response.status;const text=await response.text(); data=text?JSON.parse(text):null;
  if(status!==expected) error=data?.error?.code||`HTTP_${status}`;
  if(status===200 && method==='PUT' && route.endsWith('/submission')){
   const valid=data?.reviewerId===actor&&['bestPresenterId','worstPresenterId','comment'].every(k=>data[k]===body[k])&&data.submissionDateTime?.endsWith('+08:00');
   if(!valid)error='ACKNOWLEDGEMENT_MISMATCH';
   else acknowledged.set(`${data.week}/${actor}`,data);
  }
 }catch(e){error=e.name||'REQUEST_FAILED';}
 finally{inflight--;records.push({group,method,route,actor,status,expected,ms:performance.now()-begin,startedMs:begin-startTime,error:error??null});}
 if(error) return {failure:error,status};return data;
}
function ensureResponses(group){check(!records.some(r=>r.group===group&&r.error),`${group}: all expected responses`);}
async function batch(group,items,concurrency,operation){
 let next=0;await Promise.all(Array.from({length:Math.min(concurrency,items.length)},async()=>{while(next<items.length){const item=items[next++];await operation(item);}}));ensureResponses(group);
}
async function sample(){
 if(sampleBusy||!monitoring)return;sampleBusy=true;
 try{
  const [stats,db,proc]=await Promise.all([
   exec('docker',['stats','--no-stream','--format','{{json .}}','se-vote-t16-app','se-vote-t16-db']),
   exec('docker',['exec','se-vote-t16-db','psql','-U','t16','-d','t16_stress','-tAc',"SELECT json_build_object('connections',count(*),'active',count(*) FILTER (WHERE state='active'),'waiting',count(*) FILTER (WHERE wait_event_type='Lock')) FROM pg_stat_activity WHERE datname='t16_stress';"]),
   exec('docker',['exec','se-vote-t16-app','sh','-c','cat /proc/1/status; cat /sys/fs/cgroup/memory.current; cat /sys/fs/cgroup/memory.events'])
  ]);
  samples.push({at:new Date().toISOString(),elapsedSec:(performance.now()-startTime)/1000,containers:stats.stdout.trim().split('\n').map(JSON.parse),database:JSON.parse(db.stdout.trim()),process:proc.stdout.trim(),generator:{rss:process.memoryUsage().rss,eventLoopP99Ms:delay.percentile(99)/1e6,inflight}});
 }catch(e){samples.push({at:new Date().toISOString(),error:e.message});}
 finally{sampleBusy=false;}
}
function choices(i,count){return i>196?{bestPresenterId:presenter(2),worstPresenterId:presenter(1)}:{bestPresenterId:presenter(1),worstPresenterId:presenter(2)};}
function ballot(i,count,marker){
 let selected=count===1?{bestPresenterId:null,worstPresenterId:null}:choices(i,count);
 if(marker==='balanced-save'){
  const pairs=[[1,2],[1,3],[2,1],[2,3],[3,1],[3,2]],pair=pairs[(i-1)%6];
  selected={bestPresenterId:presenter(pair[0]),worstPresenterId:presenter(pair[1])};
 }
 return {...selected,comment:`T16 ${marker} ${id(i)} 回饋：清楚的說明，"例子"\n第二行`};
}
async function schedule(week,count){return request('setup','POST',`/api/weeks/${week}/presenters/batch`,{presenters:Array.from({length:count},(_,i)=>({presenterId:presenter(i+1),presentOrder:i+1}))});}
async function saveBurst(week,count,group,concurrency=200,indices=Array.from({length:200},(_,i)=>i+1)){
 const before=records.length;await batch(group,indices,concurrency,i=>request(group,'PUT',`/api/weeks/${week}/submission`,ballot(i,count,group),id(i)));
 const rs=records.slice(before).filter(r=>r.group===group), launches=rs.map(r=>r.startedMs);
 bursts.push({group,count:rs.length,concurrency,launchSpanMs:Math.max(...launches)-Math.min(...launches)});
 if(concurrency===200)check(Math.max(...launches)-Math.min(...launches)<1000,`${group}: all requests launched within one second`);
}
async function reconcile(week,group){
 const stored=await request('readback','GET',`/api/weeks/${week}/submissions`);
 check(Array.isArray(stored?.items),`${group}: list available`);
 const unique=new Set(stored.items.map(r=>r.reviewerId));check(unique.size===stored.items.length,`${group}: unique reviewer/week`);
 for(const row of stored.items){const ack=acknowledged.get(`${week}/${row.reviewerId}`);if(ack)check(JSON.stringify(ack)===JSON.stringify(row),`${group}: final acknowledged content ${row.reviewerId}`);}
 await batch(group,stored.items,200,async row=>{
  const context=await request(group,'GET',`/api/weeks/${week}/context`,undefined,row.reviewerId);
  check(JSON.stringify(context.submission)===JSON.stringify(row),`${group}: identity and saved read-back ${row.reviewerId}`);
 });
 fs.writeFileSync(path.join(output,`week-${week}-submissions.json`),JSON.stringify(stored,null,2));
 fs.writeFileSync(path.join(output,`${group}-submissions.json`),JSON.stringify(stored,null,2));return stored.items;
}
async function finishWeek(week,override=false){
 const before=await reconcile(week,`w${week}-readback`);
 const conclusion=await request(`w${week}-conclude`,'POST',`/api/weeks/${week}/conclude`);
 check(conclusion?.reviewerGradeRowsWritten===200,`week ${week}: exactly 200 reviewer grades`);
 const initial=await request('readback','GET',`/api/weeks/${week}/reviewer-grades`);
 if(override){check(initial.items.find(r=>r.reviewerId===id(200)).grade===60,`week ${week}: reversed reviewer initially 60`);await request(`w${week}-override`,'PUT',`/api/weeks/${week}/reviewer-grades/${id(200)}/override`,{grade:100});}
 const final=await request('readback','GET',`/api/weeks/${week}/reviewer-grades`);
 await request(`w${week}-recalculate`,'POST',`/api/weeks/${week}/presenter-grades/recalculate`);
 const presenters=await request('readback','GET',`/api/weeks/${week}/presenter-grades`);
 const after=await request('readback','GET',`/api/weeks/${week}/reviewer-grades`);
 check(JSON.stringify(final)===JSON.stringify(after),`week ${week}: presenter recalc preserves reviewer grades`);
 const absences=await request('readback','GET',`/api/weeks/${week}/absences`);
 const exports=[];
 for(const kind of ['reviewer-grades','presenter-grades','submissions','votes','absences']) exports.push({kind,...await request(`w${week}-export-${kind}`,'POST',`/api/weeks/${week}/exports/${kind}`,undefined,'admin',201)});
 fs.writeFileSync(path.join(output,`week-${week}-snapshot.json`),JSON.stringify({week,conclusion,submissions:before,initialReviewerGrades:initial.items,reviewerGrades:final.items,presenterGrades:presenters.items,absences:absences.items,exports},null,2));
}
const everyone=Array.from({length:200},(_,i)=>i+1);
let failure;
try{
 await sample();sampler=setInterval(()=>void sample(),10000);
 if(phase==='prepare'){
  const login=await request('setup','POST','/api/auth/login',{username:'t16-ta',password:'t16-local-admin-only'},'anonymous');check(!!login?.token,'admin login');tokens.set('admin',login.token);
  const roster='studentId,name,classType,email\r\n'+everyone.map(i=>`${id(i)},壓力測試${i},true,r${i}@example.invalid\r\n`).join('')+Array.from({length:4},(_,i)=>`${presenter(i+1)},測試報告者${i+1},false,p${i+1}@example.invalid\r\n`).join('');
  const form=new FormData();form.append('file',new Blob([roster],{type:'text/csv'}),'t16-synthetic-roster.csv');
  const imported=await request('setup','POST','/api/students/import',form,'admin',201);check(imported?.reviewersCreated===200,'200 reviewers imported through API');
  const probe=await request('setup','POST','/api/auth/login',{username:id(1),password:initialPassword},'anonymous');
  check(!!probe?.token,'first-login capability check');
  const requiresActivation=probe.mustChangePassword===true;
  if(requiresActivation){
   await batch('activation',everyone,50,async i=>{
    const login=await request('activation','POST','/api/auth/login',{username:id(i),password:initialPassword},'anonymous');
    check(login?.mustChangePassword===true,`initial credential is restricted for reviewer ${i}`);
    tokens.set(id(i),login.token);
    await request('activation','POST','/api/password/change',{oldPassword:initialPassword,newPassword:fixturePassword(i)},id(i),204);
    tokens.delete(id(i));
   });
  }
  for(const concurrency of [50,100,200]){
   const group=`login-${concurrency}`;
   await batch(group,everyone,concurrency,async i=>{const login=await request(group,'POST','/api/auth/login',{username:id(i),password:requiresActivation?fixturePassword(i):initialPassword},'anonymous');if(login?.token)tokens.set(id(i),login.token);});
   check(everyone.every(i=>tokens.has(id(i))),`${group}: all identities authenticated`);
  }
  for(const [week,count,concurrency] of [[2,2,50],[3,3,100],[1,4,200]]){
   await schedule(week,count);
   await batch(`context-${concurrency}`,everyone,concurrency,async i=>{const ctx=await request(`context-${concurrency}`,'GET',`/api/weeks/${week}/context`,undefined,id(i));check(ctx?.reviewer?.reviewerId===id(i)&&ctx.presenters.length===count,`context identity ${concurrency}/${i}`);});
   await saveBurst(week,count,`first-save-${concurrency}`,concurrency);
   await saveBurst(week,count,`replacement-${concurrency}`,concurrency);
   if(week!==1)await finishWeek(week,true);
  }
  const before=await request('readback','GET','/api/weeks/1/context',undefined,id(1));
  const response=await request('negative-expected','PUT','/api/weeks/1/submission',{bestPresenterId:presenter(1),worstPresenterId:presenter(1),comment:''},id(1),422);
  check(response?.error?.code==='INVALID_BALLOT','intentional invalid ballot returns 422');
  const after=await request('readback','GET','/api/weeks/1/context',undefined,id(1));check(JSON.stringify(before)===JSON.stringify(after),'invalid save preserves acknowledged row');
  // Two simultaneous identical retries for each identity must retain one row.
  await Promise.all(everyone.map(async i=>{const body=ballot(i,4,'idempotent-retry');await Promise.all([request('same-user-retry','PUT','/api/weeks/1/submission',body,id(i)),request('same-user-retry','PUT','/api/weeks/1/submission',body,id(i))]);}));ensureResponses('same-user-retry');
  await reconcile(1,'pre-soak-readback');
 }else if(phase==='soak'){
  const duration=15*60*1000,begin=performance.now();
  // 200 persistent identities, one operation every three seconds each: ~66.7 requests/s.
  // A fourth of operations are saves; stagger starts across one three-second cycle.
  await Promise.all(everyone.map(async i=>{
   await wait((i-1)*15);let n=0;
   while(performance.now()-begin<duration){
    const scheduled=performance.now();
    if((n+i)%4===0){const body=ballot(i,4,`soak-${n}`);await request('soak-save','PUT','/api/weeks/1/submission',body,id(i));}
    else{const context=await request('soak-context','GET','/api/weeks/1/context',undefined,id(i));check(context?.reviewer?.reviewerId===id(i),`soak identity ${i}/${n}`);}
    n++;await wait(Math.max(0,3000-(performance.now()-scheduled)));
   }
  }));
  ensureResponses('soak-save');ensureResponses('soak-context');
  await reconcile(1,'post-soak-readback');
 }else if(phase==='recovery'){
  const begin=performance.now();
  while(performance.now()-begin<300000){await request('recovery-probe','GET','/api/weeks/1/context',undefined,id(1));await wait(10000);}
  await saveBurst(1,4,'recovery-save',200);
  await batch('recovery-context',everyone,200,i=>request('recovery-context','GET','/api/weeks/1/context',undefined,id(i)));
  await reconcile(1,'recovery-readback');
 }else{
  await finishWeek(1,true);
  await schedule(4,3);
  for(const i of [2,3])await request('setup','PUT',`/api/weeks/4/presenters/${presenter(i)}/absence`);
  await request('setup','PUT',`/api/weeks/4/absences/${presenter(3)}/leave`,{leave:true});
  await batch('rollcall-context',everyone,200,async i=>{const ctx=await request('rollcall-context','GET','/api/weeks/4/context',undefined,id(i));check(ctx.mode==='ROLL_CALL'&&ctx.presenters.length===1,`roll-call mode ${i}`);});
  await saveBurst(4,1,'rollcall-save',200);await finishWeek(4);
  await schedule(5,3);await saveBurst(5,3,'balanced-save',200);await finishWeek(5);
  for(const [week,missing] of [[6,[198,199,200]],[7,[198,199]]]){
   await schedule(week,1);
   await saveBurst(week,1,`attendance-${week}-save`,200,everyone.filter(i=>!missing.includes(i)));
   await request(`w${week}-conclude`,'POST',`/api/weeks/${week}/conclude`);
   if(week===6)await request('leave-check','PUT',`/api/weeks/6/absences/${id(200)}/leave`,{leave:true});
   const reviewers=await request('readback','GET',`/api/weeks/${week}/reviewer-grades`);
   check(reviewers.items.find(r=>r.reviewerId===id(198)).grade===(week===6?75:0),`week ${week}: first/second absence grade`);
   check(reviewers.items.find(r=>r.reviewerId===id(200)).grade===(week===6?null:100),`week ${week}: leave NULL / return 100`);
   const exports=[];for(const kind of ['reviewer-grades','presenter-grades','submissions','votes','absences'])exports.push({kind,...await request(`w${week}-export-${kind}`,'POST',`/api/weeks/${week}/exports/${kind}`,undefined,'admin',201)});
   const detail={submissions:(await request('readback','GET',`/api/weeks/${week}/submissions`)).items,presenterGrades:(await request('readback','GET',`/api/weeks/${week}/presenter-grades`)).items,absences:(await request('readback','GET',`/api/weeks/${week}/absences`)).items};
   fs.writeFileSync(path.join(output,`week-${week}-attendance-detail.json`),JSON.stringify(detail,null,2));
   fs.writeFileSync(path.join(output,`week-${week}-attendance.json`),JSON.stringify({week,reviewerGrades:reviewers.items,exports},null,2));
  }
  const denied=await request('negative-expected','PUT','/api/weeks/7/submission',ballot(198,1,'denied'),id(198),403);check(denied?.error?.code==='REVIEWER_DISQUALIFIED','stale token cannot submit after disqualification');
  const sql="SELECT json_build_object('reviewers',(SELECT count(*) FROM reviewer),'students',(SELECT count(*) FROM student),'duplicateSubmissions',(SELECT count(*) FROM (SELECT reviewer_id,week FROM form_submission GROUP BY reviewer_id,week HAVING count(*)>1) s),'duplicateGrades',(SELECT count(*) FROM (SELECT reviewer_id,week FROM reviewer_grade GROUP BY reviewer_id,week HAVING count(*)>1) s),'qualification',(SELECT json_object_agg(is_qualified,n) FROM (SELECT is_qualified,count(*) n FROM reviewer GROUP BY is_qualified) s),'submissionCounts',(SELECT json_object_agg(week,n) FROM (SELECT week,count(*) n FROM form_submission GROUP BY week) s),'gradeCounts',(SELECT json_object_agg(week,n) FROM (SELECT week,count(*) n FROM reviewer_grade GROUP BY week) s),'reviewerGrades',(SELECT json_agg(json_build_object('reviewerId',reviewer_id,'week',week,'supportA',support_a,'supportC',support_c,'grade',grade) ORDER BY week,reviewer_id) FROM reviewer_grade),'deadlocks',(SELECT deadlocks FROM pg_stat_database WHERE datname='t16_stress'));";
  const db=await exec('docker',['exec','se-vote-t16-db','psql','-U','t16','-d','t16_stress','-tAc',sql]);
  fs.writeFileSync(path.join(output,'database-final.json'),db.stdout.trim());
  const state=await exec('docker',['inspect','se-vote-t16-app','--format','{{json .State}}|{{.RestartCount}}']);
  const [applicationState,restartCount]=state.stdout.trim().split('|');
  const jar=await exec('docker',['exec','se-vote-t16-app','sha256sum','/app/app.jar']);
  fs.writeFileSync(path.join(output,'runtime-final.json'),JSON.stringify({applicationState:JSON.parse(applicationState),restartCount:Number(restartCount),jarSha256:jar.stdout.split(' ')[0],capturedAt:new Date().toISOString()},null,2));
 }
 check(!records.some(r=>r.error),'all requests have expected status');
}catch(e){failure=e.message;console.error(`T16 ${phase}: ${failure}`);}
finally{
 clearInterval(sampler);while(sampleBusy)await wait(50);await sample();monitoring=false;delay.disable();
 fs.writeFileSync(sessionFile,JSON.stringify(Object.fromEntries(tokens)),{mode:0o600});
 const grouped={};for(const r of records){(grouped[r.group]??=[]).push(r);}
 const summary=Object.fromEntries(Object.entries(grouped).map(([name,rs])=>{const sorted=rs.map(r=>r.ms).sort((a,b)=>a-b),p=q=>sorted[Math.max(0,Math.ceil(sorted.length*q)-1)];return [name,{requests:rs.length,unexpectedErrors:rs.filter(r=>r.error).length,p50Ms:p(.5),p95Ms:p(.95),p99Ms:p(.99),maxMs:sorted.at(-1),spanSeconds:(Math.max(...rs.map(r=>r.startedMs+r.ms))-Math.min(...rs.map(r=>r.startedMs)))/1000}];}));
 const result={phase,started,finished:new Date().toISOString(),passed:!failure,failure:failure??null,elapsedSeconds:(performance.now()-startTime)/1000,requests:records.length,peakInflight,bursts,summary,assertions:assertions.length,failedAssertions:assertions.filter(a=>!a.passed),generator:{node:process.version,cpu:process.cpuUsage(startCpu),rss:process.memoryUsage().rss,eventLoopP99Ms:delay.percentile(99)/1e6,eventLoopMaxMs:delay.max/1e6,hostCpu:os.cpus()[0].model},samples: samples.length};
 fs.writeFileSync(path.join(output,`${phase}-results.json`),JSON.stringify(result,null,2));
 fs.writeFileSync(path.join(output,`${phase}-requests.json`),JSON.stringify(records));
 fs.writeFileSync(path.join(output,`${phase}-resources.json`),JSON.stringify(samples,null,2));
 fs.writeFileSync(path.join(output,`${phase}-acknowledged-submissions.json`),JSON.stringify([...acknowledged.values()]));
 console.log(JSON.stringify(result,null,2));if(failure)process.exitCode=1;
}
