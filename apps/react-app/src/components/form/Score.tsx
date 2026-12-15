import { Button, FormControl, FormControlLabel, FormLabel, Radio, RadioGroup, Stack, Typography } from '@mui/material';
import type { Presenter } from '../../types/presenter';
export default function Score({ presenters, best, worst, onChange }: {
  presenters: Presenter[]; best: string | null; worst: string | null;
  onChange: (best: string | null, worst: string | null) => void;
}) {
  return <Stack spacing={3}>
    <Typography>請選擇一位最佳及另一位最差報告者，其餘自動列為 B。</Typography>
    <Stack direction={{ xs: 'column', md: 'row' }} spacing={4}>
      {(['best', 'worst'] as const).map(choice => <FormControl key={choice} sx={{ flex: 1 }}>
        <FormLabel id={choice + '-label'}>{choice === 'best' ? '最佳報告者（A）' : '最差報告者（C）'}</FormLabel>
        <RadioGroup aria-labelledby={choice + '-label'} name={choice} value={(choice === 'best' ? best : worst) ?? ''}
          onChange={event => onChange(choice === 'best' ? event.target.value : best, choice === 'worst' ? event.target.value : worst)}>
          {presenters.map(p => <FormControlLabel key={p.presenterId} value={p.presenterId}
            disabled={p.presenterId === (choice === 'best' ? worst : best)} control={<Radio />}
            label={p.presentOrder + '. ' + p.presenterName + '（' + p.presenterId + '）'} />)}
        </RadioGroup>
      </FormControl>)}
    </Stack>
    <Stack direction="row" spacing={2}>
      <Button onClick={() => onChange(worst, best)} disabled={!best && !worst}>交換最佳與最差</Button>
      <Button onClick={() => onChange(null, null)} disabled={!best && !worst}>清除選擇</Button>
    </Stack>
  </Stack>;
}
