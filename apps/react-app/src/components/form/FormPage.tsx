import { useEffect, useRef, useState } from 'react';
import axios from 'axios';
import { Alert, Box, Button, CircularProgress, Container, Paper, Stack, Step, StepLabel, Stepper, Typography } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import api, { apiError } from '../../lib/axios';
import { useAuth } from '../../context/AuthContext';
import { useWeeklyContext } from '../../hook/useWeeklyContext';
import { ballotError, contextKey, draftKey, restoreDraft, submissionPayload, type BallotDraft } from '../../lib/voting';
import type { Submission, WeeklyContext } from '../../types/presenter';
import { ROUTES } from '../../constants/routes';
import ColorModeSelect from '../../shared-theme/ColorModeSelect';
import Rule from './Rule';
import Score from './Score';
import Comment from './Comment';
import Info from './Info';
import InfoMobile from './InfoMobile';
function readDraft(context: WeeklyContext) {
  try { return restoreDraft(context, sessionStorage.getItem(draftKey(context))); }
  catch { return restoreDraft(context, null); }
}
function BallotEditor({ context, invalidate }: { context: WeeklyContext; invalidate: (message: string) => void }) {
  const [draft, setDraft] = useState(() => readDraft(context));
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<Submission | null>(context.submission);
  const [busy, setBusy] = useState(false);
  const [editing, setEditing] = useState(!context.submission || (() => {
    try { return sessionStorage.getItem(draftKey(context)) !== null; } catch { return false; }
  })());
  const mounted = useRef(true);
  const { logout } = useAuth();
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  const steps = context.mode === 'VOTING' ? ['投票說明', '最佳與最差', '留言與確認'] : ['點名說明', '留言與確認'];
  useEffect(() => {
    if (!editing) return;
    try { sessionStorage.setItem(draftKey(context), JSON.stringify(draft)); } catch { /* Storage is optional. */ }
  }, [context, draft, editing]);
  const change = (values: Partial<BallotDraft>) => { setDraft(current => ({ ...current, ...values })); setError(null); };
  const submit = async () => {
    const invalid = ballotError(context, draft);
    if (invalid) { setError(invalid); return; }
    setBusy(true); setError(null);
    try {
      const response = await api.put<Submission>(`/api/weeks/${context.week}/submission`, submissionPayload(context, draft));
      if (!mounted.current) return;
      try { sessionStorage.removeItem(draftKey(context)); } catch { /* Storage is optional. */ }
      setSaved(response.data);
      setDraft(current => ({ ...current, baseTimestamp: response.data.submissionDateTime }));
      setEditing(false);
    } catch (failure) {
      if (!mounted.current) return;
      if (axios.isAxiosError(failure) && failure.response?.status === 401) { logout(); return; }
      const code = axios.isAxiosError(failure) ? failure.response?.data?.error?.code : undefined;
      if (['INVALID_BALLOT', 'REVIEWER_DISQUALIFIED', 'NO_CLASS'].includes(code)) {
        try { sessionStorage.removeItem(draftKey(context)); } catch { /* Storage is optional. */ }
        invalidate(apiError(failure));
      }
      setError(apiError(failure));
    } finally { if (mounted.current) setBusy(false); }
  };
  const summary = { context, best: draft.bestPresenterId, worst: draft.worstPresenterId };
  if (!editing && saved) return <Stack spacing={3}>
    <Alert severity="success">{context.mode === 'VOTING' ? '投票' : '點名'}已送出。</Alert>
    <Typography>伺服器記錄時間（UTC+8）：{saved.submissionDateTime}</Typography>
    <Info context={context} best={saved.bestPresenterId} worst={saved.worstPresenterId} />
    <Typography sx={{ whiteSpace: 'pre-wrap', overflowWrap: 'anywhere' }}>留言：{saved.comment || '未填寫'}</Typography>
    <Button variant="outlined" onClick={() => setEditing(true)}>修改本週內容</Button>
  </Stack>;
  return <Stack spacing={3}>
    <Stepper activeStep={draft.step} alternativeLabel>{steps.map(label => <Step key={label}><StepLabel>{label}</StepLabel></Step>)}</Stepper>
    <Box sx={{ display: { xs: 'none', md: 'block' } }}><Info {...summary} /></Box>
    <Box sx={{ display: { xs: 'block', md: 'none' } }}><InfoMobile {...summary} /></Box>
    {error && <Alert severity="error">{error}</Alert>}
    <Box component="fieldset" disabled={busy} sx={{ border: 0, p: 0, m: 0, minWidth: 0 }}>
      {draft.step === 0 ? <Rule mode={context.mode} /> : context.mode === 'VOTING' && draft.step === 1 ?
        <Score presenters={context.presenters} best={draft.bestPresenterId} worst={draft.worstPresenterId}
          onChange={(bestPresenterId, worstPresenterId) => change({ bestPresenterId, worstPresenterId })} /> :
        <Comment comment={draft.comment} onCommentChange={comment => change({ comment })} />}
    </Box>
    <Stack direction="row" justifyContent="space-between" spacing={2}>
      <Button disabled={busy || draft.step === 0} onClick={() => change({ step: draft.step - 1 })}>上一步</Button>
      {draft.step < steps.length - 1 ? <Button variant="contained" disabled={busy} onClick={() => {
        if (context.mode === 'VOTING' && draft.step === 1) {
          const invalid = ballotError(context, draft);
          if (invalid) { setError(invalid); return; }
        }
        change({ step: draft.step + 1 });
      }}>下一步</Button> : <Button variant="contained" disabled={busy} onClick={() => void submit()}>{busy ? '正在送出……' : context.mode === 'VOTING' ? '送出投票' : '送出點名'}</Button>}
    </Stack>
  </Stack>;
}
export default function FormPage() {
  const { context, loading, error, reload } = useWeeklyContext();
  const { logout } = useAuth();
  const navigate = useNavigate();
  const [notice, setNotice] = useState<string | null>(null);
  useEffect(() => {
    window.addEventListener('focus', reload);
    return () => window.removeEventListener('focus', reload);
  }, [reload]);
  return <Container maxWidth="md" sx={{ pt: 10, pb: 4 }}>
    <Stack direction="row" flexWrap="wrap" gap={1} justifyContent="flex-end" sx={{ mb: 3 }}>
      <Button onClick={reload}>重新載入本週資料</Button>
      <Button onClick={() => navigate(ROUTES.CHANGE_PASSWORD)}>修改密碼</Button>
      <Button onClick={logout}>登出</Button><ColorModeSelect />
    </Stack>
    <Paper variant="outlined" sx={{ p: { xs: 2, sm: 4 } }}>
      <Stack spacing={3}>
        <Typography variant="h4" component="h1">本週課程</Typography>
        {notice && <Alert severity="warning" onClose={() => setNotice(null)}>{notice} 請依重新載入後的本週資料操作。</Alert>}
        {loading ? <Stack direction="row" spacing={2}><CircularProgress aria-label="正在載入本週資料" /><Typography>正在載入本週資料……</Typography></Stack> :
          error ? <Alert severity="error">{error} 請按「重新載入本週資料」重試。</Alert> : context && <>
            <Typography>第 {context.week} 週</Typography>
            {!context.reviewer.isQualified ? <Alert severity="warning">你已失去評分資格，無法投票或送出點名。如有疑問，請聯絡助教。</Alert> :
              context.mode === 'NO_CLASS' ? <Alert severity="info">本週未上課，無須投票或點名。</Alert> :
                !context.canSubmit ? <Alert severity="warning">本週無法送出，請聯絡助教。</Alert> :
                  <BallotEditor key={contextKey(context)} context={context} invalidate={message => { setNotice(message); reload(); }} />}
          </>}
      </Stack>
    </Paper>
  </Container>;
}
