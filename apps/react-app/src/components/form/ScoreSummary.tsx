import { Stack, Typography } from '@mui/material';
import type { WeeklyContext } from '../../types/presenter';
export interface SummaryProps { context: WeeklyContext; best: string | null; worst: string | null }
export default function ScoreSummary({ context, best, worst }: SummaryProps) {
  const name = (id: string | null) => context.presenters.find(p => p.presenterId === id)?.presenterName ?? '尚未選擇';
  return <Stack spacing={1}>
    {context.mode === 'VOTING' ? <>
      <Typography>最佳（A）：{name(best)}</Typography><Typography>最差（C）：{name(worst)}</Typography>
      <Typography>其餘（B）：{context.presenters.filter(p => p.presenterId !== best && p.presenterId !== worst).map(p => p.presenterName).join('、') || '無'}</Typography>
    </> : <Typography>點名模式：不記錄最佳或最差選擇。</Typography>}
  </Stack>;
}
