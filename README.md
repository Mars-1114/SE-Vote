# SE Vote 助教操作手冊

本系統每年使用全新的資料庫，提供最佳／最差投票、點名、每週評分與 CSV 匯出。
請依下列順序操作；課前名單、報告者缺席與課後結算由助教負責，評分者使用網站提交。
系統沒有課程開關或自動截止狀態，助教須確保提交結束後才結算，並在當週完成請假處理。

規則來源：[資料表與流程](docs/model/table-desc.md)、
[評分者公式](docs/grading/reviewer-grading.md)、
[報告者公式](docs/grading/presenter-grading.md)。
下列限制採用已確認的實作契約；詳細欄位見 [後端 API](docs/backend-api.md)。

## 1. 準備環境與空白資料庫

需要 Java 25、Node 24.20.0、PowerShell 7.5，以及 PostgreSQL 14 或相容的 PostgreSQL。
原始碼建置使用隨附 Maven Wrapper；Docker 可用於資料庫或整合應用程式。
隨附 [PostgreSQL Compose](middleware/docker-compose.yaml) 對主機開放 **5433**，容器內為 **5432**。
[開發與建置指南](docs/development.md) 說明工具版本及本機／Docker 路徑。

第一次啟用或年度重設時，請由資料庫管理者建立**獨立的新資料庫**。
先確認連線目標，再執行 [空白 schema 腳本](apps/SE-form-backend/src/main/resources/db/schema-v1.sql)。
例如，以下名稱只代表明確選定的新年度資料庫，請改成實際目標：

```powershell
# 從專案根目錄執行；資料庫使用者須有建立資料庫的權限，psql 可提示輸入密碼。
createdb -h localhost -p 5433 -U isslab se_vote_2027
psql -h localhost -p 5433 -U isslab -d se_vote_2027 -c 'SELECT current_database(), current_schema(), current_user;'
psql -h localhost -p 5433 -U isslab -d se_vote_2027 -v ON_ERROR_STOP=1 -f apps/SE-form-backend/src/main/resources/db/schema-v1.sql
```

初始化遇到任何既有資料表會拒絕執行並回復交易；資料表沒有學生資料也不等於空白 schema。
不要對共享資料庫執行刪表、清表或覆蓋初始化。沒有歷史資料轉換／搬移步驟。
另建 schema 的連線設定與驗證方式見 [資料庫指南](docs/database-schema.md)。

## 2. 設定、啟動與年度交接

私人設定為 apps/SE-form-backend/application.yaml，不納入 Git。
第一次使用才從 application-example.yaml 建立；**已存在時保留原檔**：

```powershell
Set-Location apps/SE-form-backend
if (-not (Test-Path -LiteralPath application.yaml)) {
    Copy-Item src/main/resources/application-example.yaml application.yaml
}
```

請在自己的私人檔案中填入實際資料；不要把真實密碼貼進手冊或版控：

| 設定 | 用途 |
| --- | --- |
| spring.datasource.url / username / password | 指向剛確認的新資料庫；主機連隨附 Compose 用 localhost:5433 |
| spring.jpa.hibernate.ddl-auto | 使用 validate，先套用空白 schema；不靠 update 轉換舊表 |
| admin.username / password | 助教登入；不需要 Student 資料列 |
| jwt.secretKey | 至少 32 bytes 的私人隨機金鑰；保持穩定才不會使既有登入權杖失效 |
| date.semesterStartDay | 實際開學週的週一，格式 yyyy-MM-dd |
| app.frontEnd.base-url / taEmail | 前端網址與聯絡信箱 |
| logging.file.path | 助教可讀取的日誌目錄 |
| csv.output-path.grades / forms / records | 成績、提交／缺席、原始票的匯出根目錄 |

成績參數使用下列結構，取代舊的頂層 score：

```yaml
grading:
  t: 0.25
  presenter-target: 90.0
  scores:
    A: 100.0
    B: 85.0
    C: 70.0
```

參數須滿足 0 ≤ t ≤ 1、100 ≥ A > B > C ≥ 0、A > presenter-target > B，且必須為有限數值。
評分者門檻固定為 **L ≤ 0.3815**，不透過設定改動。
週次、提交時間、匯出時間與日誌一律採 **UTC+08:00**，不依助教或瀏覽器時區改變。

從專案根目錄建置整合 JAR，再從後端目錄啟動：

```powershell
& ./apps/scripts/build.ps1
Set-Location apps/SE-form-backend
java -jar target/package/SE_form_backend-0.0.1-SNAPSHOT.jar --spring.config.location=file:./application.yaml
```

整合版從 http://localhost:8080 提供網站與同源 API。分開開發前端可在 apps/react-app 執行 npm run dev，
預設 http://localhost:5173 將 /api/ 代理到本機 8080；修改後端埠時使用 API_PROXY_TARGET。
完整建置指令、Unix 版本與 Dockerfile 見 [開發指南](docs/development.md)。

Docker 版本從專案根目錄建置，使用獨立的容器用設定與持久輸出目錄：

```powershell
docker build -t se-vote:local -f Dockerfile .
# 請先備妥 C:/SE-Vote-config/application.yaml 與 C:/SE-Vote-output。
docker run --name se-vote-local -p 127.0.0.1:8080:8080 --mount type=bind,source=C:/SE-Vote-config,target=/config,readonly --mount type=bind,source=C:/SE-Vote-output,target=/output se-vote:local
```

容器預設讀 /config/application.yaml，並在容器內監聽 0.0.0.0:8080。
設定中的資料庫位址須能從容器連到，例如同網路的資料庫服務名稱:5432，
或 Docker Desktop 的 host.docker.internal:5433；容器內 localhost 不是主機資料庫。
將 logging.file.path 設為 /output/logs，CSV 三類路徑設為 /output/grades、/output/forms、/output/records，
即可在主機輸出目錄保留檔案。設定檔唯讀掛載；密碼不打包進 image。

年度交接順序：保留所需匯出及舊資料庫備份 → 停止舊學期提交／服務 → 明確建立新年度資料庫並套用 schema
→ 私人設定改指向新目標、更新開學日及必要帳密 → 啟動並重新匯入名單。
本手冊不提供對現有資料庫自動 DROP／TRUNCATE 的重設指令；舊資料的保存與移除由維運另行處理。

## 3. 登入與可執行 API 範例

以下 PowerShell 7.5 範例從專案根目錄執行。（範例保留 JSON 時間字串，需支援 -DateKind String。）載入 [請求工具](docs/examples/ta-api.ps1) 只會定義函式，
不會自行發送請求。所有 Path 均保留 /api/，不要加尾斜線。
請將位址、學號與檔案換成實際資料；按本週模式選擇對應分支，不要把三種模式接在同一週操作。

```powershell
. ./docs/examples/ta-api.ps1
$baseUri = [uri]'http://localhost:8080'
$adminCredential = Get-Credential -Message '請輸入設定檔中的助教帳號與密碼'
$ta = Open-TaSession -BaseUri $baseUri -Credential $adminCredential
Invoke-TaApi -Session $ta -Method GET -Path '/api/auth/me'
$week = (Invoke-TaApi -BaseUri $baseUri -Method GET -Path '/api/info/week/current').week
Invoke-TaApi -BaseUri $baseUri -Method GET -Path '/api/info/semester'
Invoke-TaApi -BaseUri $baseUri -Method GET -Path '/api/info/email/ta'
```

Open-TaSession 實際呼叫 POST /api/auth/login，JSON 欄位為 username、password，成功回傳 token。
之後工具在每次請求加上 Authorization: Bearer 權杖。不把權杖或密碼寫進請求紀錄。
過期或 401 時重新登入。GET /api/auth/me 的助教身分包含 ADMIN；助教權杖不能代替評分者權杖投票。
課程資訊三個 GET 不需登入，week 與 year 是 JSON 整數。

### 名單與帳號

日間學生 classType=true，匯入時自動建立合格 Reviewer，初始密碼為 **000000**，資料庫只存 BCrypt 雜湊。
評分者首次登入必須更改密碼，使用新密碼重新登入後才能投票或點名。
在職專班 classType=false，供報告者登記，不建立 Reviewer，也不能以報告者身分登入投票。

CSV 必須為 UTF-8（可有 BOM），表頭順序固定如下，布林值使用小寫 true／false：

```csv
studentId,name,classType,email
115502001,示範評分者,true,r1@example.invalid
115552001,示範報告者,false,p1@example.invalid
```

學號是文字，前導零不可刪除。沒有密碼、缺席次數或資格欄位。
欄位含逗號、雙引號、換行時使用標準 CSV 引號規則。
格式、欄位、重複 ID 或已存在學號有錯，整份匯入失敗，不會只寫入前半份。
[完整虛構名單](docs/examples/demo-roster.csv) 僅供獨立測試，含 64 位評分者與 4 位報告者。

```powershell
# 將路徑換成實際名單；以下檔案只含虛構示範資料。
Invoke-TaApi -Session $ta -Method POST -Path '/api/students/import' -FilePath ./docs/examples/demo-roster.csv -ExpectedStatus 201
Invoke-TaApi -Session $ta -Method GET -Path '/api/students'
Invoke-TaApi -Session $ta -Method GET -Path '/api/students/115502001'
```

少量新增、修正與誤建帳號刪除範例：

```powershell
Invoke-TaApi -Session $ta -Method POST -Path '/api/students' -ExpectedStatus 201 -Body @{
    studentId='00123'; name='示範同學'; classType=$true; email='temporary@example.invalid'
}
Invoke-TaApi -Session $ta -Method PATCH -Path '/api/students/00123' -Body @{name='示範,同學'; email='updated@example.invalid'}
# 只適用尚未被課程紀錄引用的誤建帳號；有引用時會回傳 409 STUDENT_IN_USE。
Invoke-TaApi -Session $ta -Method DELETE -Path '/api/students/00123' -ExpectedStatus 204
```

刪除不是失格處理方式。缺席、請假與資格由每週流程維護，不得刪除已有課程紀錄的學生。

評分者自行更改密碼。忘記密碼時，請學生用名冊上的信箱寄信給助教並註明學號。
助教確認帳號歸屬後，設定個別的暫用密碼，並私下提供給學生。學生登入後須再更改密碼。

```powershell
$reviewerCredential = Get-Credential -Message '請輸入評分者學號與目前密碼'
$reviewer = Open-TaSession -BaseUri $baseUri -Credential $reviewerCredential
Invoke-TaApi -Session $reviewer -Method GET -Path '/api/auth/me'
$newPassword = Read-Host -Prompt '新密碼（至少六碼）' -AsSecureString
$newCredential = [pscredential]::new($reviewerCredential.UserName, $newPassword)
Invoke-TaApi -Session $reviewer -Method POST -Path '/api/password/change' -ExpectedStatus 204 -Body @{
    oldPassword=$reviewerCredential.GetNetworkCredential().Password
    newPassword=$newCredential.GetNetworkCredential().Password
}
$reviewer = Open-TaSession -BaseUri $baseUri -Credential $newCredential

# 確認帳號歸屬後才執行重設。學生下次登入後須變更暫用密碼。
$resetStudentId = Read-Host -Prompt '已確認帳號歸屬的學生學號'
$temporaryPassword = Read-Host -Prompt '為該學生設定的個別暫用密碼' -AsSecureString
$temporaryCredential = [pscredential]::new($resetStudentId, $temporaryPassword)
Invoke-TaApi -Session $ta -Method POST -Path '/api/password/reset' -ExpectedStatus 204 -Body @{
    studentId=$resetStudentId
    temporaryPassword=$temporaryCredential.GetNetworkCredential().Password
}
```

新密碼至少六個字元且不超過 BCrypt 的 72-byte UTF-8 上限。兩個密碼 API 成功皆為 204、沒有回應內容；
不會修改設定檔中的助教密碼。請勿把真實密碼或權杖放進範例檔案。
更改或重設密碼會使該評分者的既有登入權杖失效。重設保留評分資格與成績。

## 4. 課前：報告名單與報告者缺席

整週最多 **四位排定報告者**，包括後來缺席或請假的人；不是只計算出席人數。
報告者須先存在 Student 且為在職專班。順序為正整數。
批次與單筆皆為新增／更新指定學號，不會取代或清掉整週其他人。

```powershell
Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$week/presenters/batch" -Body @{
    presenters=@(
        @{presenterId='115552001'; presentOrder=1}
        @{presenterId='115552002'; presentOrder=2}
        @{presenterId='115552003'; presentOrder=3}
    )
}
Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$week/presenters/115552001" -Body @{presentOrder=1}
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/presenters"
```

**請在任何人提交前完成報告名單與報告者缺席記錄。**
確定缺席者才使用以下 API；它會建立該人該週的 Absence，leave=false：

```powershell
# 只在 115552003 確實缺席時執行。
Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$week/presenters/115552003/absence"
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/absences"
# 若同週假單已核准，可在結算前核准；不要把這行當成自動核准所有缺席者。
Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$week/absences/115552003/leave" -Body @{leave=$true}
```

重複記錄同週同人缺席不會累加，也不會把已核准的 leave=true 改回 false。
核准請假仍表示該報告者不參與當週投票。結算前還沒有成績時，請假回應的 presenterGrade 是 null，
不會提前新增一筆假成績。

## 5. 上課：依有效報告者人數選擇模式

有效人數＝本週 Presenter 排定名單扣除同週出現在 Absence 的人，無論 leave 為 true 或 false。

| 有效人數 | 模式 | 評分者操作 |
| --- | --- | --- |
| 0 | NO_CLASS，不上課 | 不送出表單；不做評分者缺席偵測或評分 |
| 1 | ROLL_CALL，點名 | 無投票頁，只保留選填留言與送出 |
| 2–4 | VOTING，投票 | 一位最佳與另一位最差，其餘自動為 B |

以評分者權杖讀取權威 context：

```powershell
Invoke-TaApi -Session $reviewer -Method GET -Path "/api/weeks/$week/context"
```

回應有 week、mode、reviewer、canSubmit、presenters 與 submission。
一般評分者只看見當週有效報告者。已失格者仍可登入／查詢及改密碼，但 canSubmit=false，
投票與點名都無法送出。載入失敗要重試，不能當成「不上課」。

### 投票分支：二至四位有效報告者

正常由每位評分者在網站操作；API 範例如下，必須使用該評分者自己的權杖：

```powershell
Invoke-TaApi -Session $reviewer -Method PUT -Path "/api/weeks/$week/submission" -Body @{
    bestPresenterId='115552001'
    worstPresenterId='115552002'
    comment='選填回饋'
}
```

兩個 ID 必須不同且都在 context 的有效名單。只選最佳 A 與最差 C，其他人自動為 B。
不用逐一送 A/B/C 陣列，也不送評分者身分、週次欄位、分數或瀏覽器時間。
週次來自網址，身分來自權杖，submissionDateTime 由伺服器產生。
留言可省略或為空字串，最多 200 個 UTF-16 字元單位，部分符號會占兩個單位；comment 不能是 null。
結算前同週重送為取代原提交，只保留一筆，並更新伺服器時間。

### 點名分支：一位有效報告者

網站跳過投票頁，仍可留言並送出。API 必須**明確**給兩個 null：

```powershell
Invoke-TaApi -Session $reviewer -Method PUT -Path "/api/weeks/$week/submission" -Body @{
    bestPresenterId=$null
    worstPresenterId=$null
    comment='點名回饋'
}
```

不要省略兩個選項，也不要填入唯一報告者 ID。出席且合格的評分者與該週出席報告者為 100；
缺席、請假及失格仍依下一節的優先順序處理。

### 不上課分支：零位有效報告者

沒有排定人員或排定者全數缺席都屬於 NO_CLASS。
不要請評分者送表單。課後仍可使用同一個 conclude API：
不建立評分者缺席／成績；排定但缺席的報告者仍給未請假 0、核准請假 NULL。
若本週根本沒有排定報告者，也沒有報告者成績列。

## 6. 課後：先確認提交，再結算出缺席與成績

```powershell
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/submissions"
# 確認提交已結束、名單與課前缺席正確後，才執行：
Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$week/conclude"
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/absences"
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/reviewer-grades"
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/presenter-grades"
```

conclude 是同一個交易中的完整流程：**先偵測評分者缺席並重算資格，再計算評分者，最後計算報告者**。
評分者該週沒有提交就建立一次缺席；既有核准請假不會被覆蓋。
累計截至該週的 leave=false 缺席達兩次，當次立即失格；保留帳號及紀錄，不刪除學生。
助教不能用報告者缺席 API 標記評分者，也不能在有有效同週提交之後將該評分者改記缺席或核准請假。

有上課時，評分者採下列第一個符合的結果；直接給分者不參與支持度計算：

| 優先序 | 條件 | 成績 | supportA / supportC |
| --- | --- | --- | --- |
| 1 | 已失格 | 0 | NULL / NULL |
| 2 | 合格、同週核准請假 | NULL | NULL / NULL |
| 3 | 合格、同週未請假缺席 | 75 | NULL / NULL |
| 4 | 合格、點名出席 | 100 | NULL / NULL |
| 5 | 合格、投票出席 | L ≤ 0.3815 為 60，否則 100 | 計算後的原始支持度 |

L=(supportA+supportC)/2，只依原始值比較；不保存 L，也不先四捨五入。
支持度在完整有效同儕群中計算一次，不因某人得到 60 就再次排除重算。
系統前提為足夠評分者（>50），投票模式有效報告者為 2–4 位。

報告者同週核准請假為 NULL、未請假缺席為 0；點名的出席報告者為 100。
投票模式只採 **ReviewerGrade.grade=100** 的有效票（包含合規助教覆寫），
按設定 A/B/C 加權平均，再對整組套用共同調整：
delta=max(0, presenter-target − max(原始報告者分數))，每位有效報告者加同一個 delta。
缺席者的 0／NULL 不參與調整。舊 z-score 過濾不再使用。

回應 summary 的 RowsWritten 是該次寫入／取代的結果筆數，即使值未變也可能計入。
**尚未做助教覆寫前**，輸入不變的重複結算不會重複新增缺席或把第一次缺席誤算為兩次。
遇到特殊狀況可補結算舊週次。該週成績依當週的缺席紀錄計算，目前評分資格則依最新已結算週次計算；後續週次已寫入的成績維持原值。
重複回傳 reviewerAbsencesCreated=0 也不代表所有人出席，而是沒有新增的缺席列。

## 7. 當週核准請假與合規覆寫

### 真實缺席的當週假單

評分者缺席列通常在結算時建立，請先核對缺席，再核准：

```powershell
# 此人本週必須是真實缺席、沒有有效提交，並已有 Absence。
Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$week/absences/115502063/leave" -Body @{leave=$true}
```

只接受 leave=true，沒有撤銷請假的 API。找不到缺席列會回傳 404。
評分者會重算截至該週的未請假缺席數：少於兩次恢復合格並將已有成績改為 NULL；
若仍有至少兩次未請假缺席，保持失格與 0。支持度在這兩種情況皆為 NULL。
報告者已有成績時，核准後改為 NULL。重試核准不重複增加資料。
核准真正缺席者的請假不重算其他人的支持度；不要先提交有效票，再要求撤票／請假。

**本週過後不受理補登假單或申訴；順序與期限由助教依本手冊維持，系統不自動鎖週。**
NULL 代表該週不納入外部最終出席成績平均，不是 0 分；學期平均不在此系統範圍內。

### 支持度 60 的助教覆寫

先完成全體評分者結算，再查看提交留言與原始成績。
僅限**合格、出席、有效投票且原本為支持度計算 60** 的人，改為 100：

```powershell
Invoke-TaApi -Session $ta -Method PUT -Path "/api/weeks/$week/reviewer-grades/115502061/override" -Body @{grade=100}
```

不接受其他目標分數；不能將缺席 75、失格 0、請假 NULL、點名或沒有有效票的人改為 100。
覆寫保留支持度，並在同一交易中從原始票**重算整個有效報告組**的加權平均及共同調整。
符合條件且已為 100 的重試為 no-op，presenterGradesRecalculated=0；系統不另存「曾被覆寫」旗標。

**覆寫之後，不得再執行完整 conclude／評分者重算，否則會覆蓋助教結果。**
需要重新產生報告者結果時只使用：

```powershell
Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$week/presenter-grades/recalculate"
Invoke-TaApi -Session $ta -Method GET -Path "/api/weeks/$week/presenter-grades"
```

這個動作保留評分者最終成績與支持度。投票模式的評分者成績尚未齊全時回傳 409 GRADING_NOT_READY，
不會代為結算。沒有一般性的任意改評分者／報告者分數 API。

## 8. 匯出與交付成績

助教可用五種 POST 產生**伺服器端檔案**；沒有請求內容，不是瀏覽器下載 API：

```powershell
foreach ($kind in @('reviewer-grades','presenter-grades','submissions','votes','absences')) {
    Invoke-TaApi -Session $ta -Method POST -Path "/api/weeks/$week/exports/$kind" -ExpectedStatus 201
}
```

| kind | 精確表頭順序 | 根目錄 |
| --- | --- | --- |
| reviewer-grades | week,reviewerId,supportA,supportC,grade | csv.output-path.grades |
| presenter-grades | week,presenterId,grade | csv.output-path.grades |
| submissions | week,reviewerId,bestPresenterId,worstPresenterId,comment,submissionDateTime | csv.output-path.forms |
| votes | week,reviewerId,presenterId,score | csv.output-path.records |
| absences | week,studentId,leave | csv.output-path.forms |

成功為 201，回應含 week、kind、fileName、relativePath、rowCount、encoding=UTF-8、generatedAt。
例如 relativePath 為 2/reviewer-grades_20261216T150000+0800_隨機唯一值.csv；
相對路徑接在該類根目錄之後，rowCount 不包含表頭。相同秒重匯會得到不同檔案，不附加到前一個檔案。

檔案為 UTF-8 無 BOM、逗號分隔、CRLF 記錄分隔；引號與多行留言會正確跳脫並完整保留。
在 Excel 查看留言時，請用「資料 → 從文字/CSV」匯入，並將欄位設為文字。使用 Google 試算表時，請用「檔案 → 匯入」，並取消勾選自動轉換文字為數字、日期和公式的選項。實際操作請見 [匯出說明](docs/exports.md#csv-semantics)。
NULL 的 grade／support／選項是**空欄位**，不是文字 NULL、0 或 NaN。
非 NULL 成績只在顯示／匯出時由未捨入原值做一次一位小數 HALF_UP：
88.25→88.3、88.24→88.2、88.249→88.2；不改儲存值或計算用值。
支持度保留可還原原 double 的精度，不格式化成一位小數。
API 的 gradeDisplay 供顯示，CSV 直接在 grade 欄輸出一位小數；NULL 的 grade 與 gradeDisplay 都為 JSON null。

評分者一人一週一筆，含 0.0、75.0 與 NULL；報告者含缺席／請假者並按報告順序排序。
沒有結果列與存在一列 NULL 成績不同。沒有符合資料時為只有表頭的合法匯出，不會偷跑評分。
點名選項／支持度為空，點名及不上課的 votes 匯出沒有票列。
**votes 是原始有效票，包含拿到 60 的票，不採 grade=100 篩選**；只有報告者實際計分才篩選最終 100。
匯出檔不含密碼／雜湊。學號用文字匯入試算表，避免遺失前導零。

完成請假／覆寫後重新匯出，使用新檔交付；詳細排序、字元及檔案規則見 [匯出契約](docs/exports.md)。

## 9. 出錯與日誌

| 回應 | 處理方式 |
| --- | --- |
| 400 INVALID_REQUEST / INVALID_CSV | 核對欄位、型別、CSV 表頭；週次／順序是整數，ID 是文字 |
| 401 UNAUTHENTICATED | 重新登入；核對助教／學生帳密及權杖是否過期 |
| 403 FORBIDDEN / REVIEWER_DISQUALIFIED | 核對權限與資格；助教不能用自身權杖投票 |
| 404 NOT_FOUND | 核對學號、週次，以及請假前是否真的已有缺席列 |
| 409 DUPLICATE_STUDENT / STUDENT_IN_USE | 重複名單整份拒絕；被課程引用的學生不能刪除 |
| 409 PRESENTER_LIMIT_EXCEEDED / GRADING_NOT_READY / NO_CLASS | 核對整週最多四人、先完成評分者結算，或確認本週不上課 |
| 422 INVALID_BALLOT / OVERRIDE_NOT_ELIGIBLE | 重讀 context，核對兩位不同有效報告者或覆寫條件 |
| 500 EXPORT_FAILED / INTERNAL_ERROR | 檢查日誌、資料庫及輸出目錄權限，失敗時不要當成已完成 |

匯出只有完整寫入並發布檔案後才回報成功；失敗不回成功檔案資訊，也不發布看似完成的部分 CSV。
Host 從後端工作目錄啟動時，預設日誌為 apps/backend-output/logs/se-vote.log；
CSV 在 apps/backend-output/grades、forms、records 的週次子目錄。
相對路徑皆以後端程序工作目錄為準，不以 README 所在位置判斷。

```powershell
Get-Content -LiteralPath apps/backend-output/logs/se-vote.log -Encoding utf8 -Tail 50
# Docker 以第 2 節的 /output 掛載與 /output/logs 設定執行時：
Get-Content -LiteralPath C:/SE-Vote-output/logs/se-vote.log -Encoding utf8 -Tail 50
docker logs --tail 50 se-vote-local
```

可在另一個終端加上 -Wait 持續追蹤日誌。檔案以 UTC+8 日期輪替，預設保留 14 天，
可調整 logging.logback.rollingpolicy.max-history。
一般 0／60／75 成績不是錯誤。請由時間、operation 或 route、week、code 找到失敗，
再看原因類別、SQL state 與安全堆疊。匯出失敗還會記錄 kind。
日誌使用中文或英文診斷；不會記錄原始密碼、權杖、完整請求或留言。
不要為排錯把秘密／學生留言貼進公開紀錄。詳見 [日誌說明](docs/backend-logging.md)。

## 10. 可重跑的虛構範例驗證

[verify-ta-examples.ps1](docs/examples/verify-ta-examples.ps1) 使用相同請求工具，
依本手冊順序驗證帳號／匯入、課前名單、提交、結算、當週請假、合規覆寫及五種匯出。
每個情境都需要**獨立空白測試資料庫與測試服務**，不得連到正在使用的課程服務。

- Voting：64 位評分者中 61 人有效投票，模擬上週第一次缺席、本週 75／失格 0／核准請假 NULL；
  檢視反向票的支持度 60 後覆寫為 100，確認報告者整組更新。
- RollCall：一位有效報告者，無最佳／最差投票；驗證出席 100、缺席 0／75、請假 NULL。
- NoClass：排定報告者全缺席，保留其 0／NULL，但不新增評分者缺席或成績。
- EmptyWeek：未排定任何報告者，兩種成績匯出皆只有表頭。

以本機獨立測試服務為例；服務應使用示範帳密、空白 schema，並讓目前週次為 2。
OutputRoot 必須對應該測試後端 CSV 三類目錄的共同父目錄。
示範會先按時間順序重播虛構上週點名作為缺席歷史，沒有核准過期請假；
正式課程只依實際當週流程操作。

```powershell
$demoCredential = Get-Credential -Message '獨立測試服務的助教帳密'
& ./docs/examples/verify-ta-examples.ps1 -BaseUri http://localhost:18094 -AdminCredential $demoCredential -Scenario Voting -OutputRoot ./apps/SE-form-backend/target/t14-manual/Voting -Week 2 -AllowSyntheticData
```

其餘情境換成相應 Scenario 與 OutputRoot，並各自連向全新空白測試目標。
腳本遇到非空名單會停止，不會重設既有資料庫。
結果寫入 OutputRoot/verified-examples.json，僅含請求方法／路徑／狀態與匯出資訊，不含權杖或密碼。
T14 的這些檢查只驗證手冊請求；完整版本發行驗收仍為後續 T15。
