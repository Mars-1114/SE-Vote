import { Alert, Stack, Typography } from '@mui/material';
import type { WeekMode } from '../../types/presenter';
export default function Rule({ mode }: { mode: WeekMode }) {
  return <Stack spacing={2}>
    <Typography variant="h5" component="h2">{mode === 'ROLL_CALL' ? '本週點名' : '投票說明'}</Typography>
    {mode === 'ROLL_CALL' ? <Alert severity="info">本週採點名模式，無須選擇最佳或最差報告者。請送出以完成點名，也可以留下回饋。</Alert> : <>
      <Typography>請從本週報告者中選出一位最佳（A）與一位最差（C），兩者必須不同。其餘報告者自動列為 B，無須逐一評分。</Typography>
      <Typography>請依本週實際報告表現投票。評分由系統依課程規則計算。</Typography>
    </>}
    <Typography>留言為選填，最多 200 個字元（部分符號會占用兩個字元）。送出後可在本頁修改並重新送出。</Typography>
  </Stack>;
}
