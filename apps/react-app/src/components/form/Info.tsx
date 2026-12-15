import { Stack, Typography } from '@mui/material';
import ScoreSummary, { type SummaryProps } from './ScoreSummary';
export default function Info(props: SummaryProps) {
  return <Stack spacing={2}><Typography variant="h6" component="h2">第 {props.context.week} 週 · {props.context.mode === 'VOTING' ? '投票摘要' : '點名摘要'}</Typography><ScoreSummary {...props} /></Stack>;
}
