import { useState } from 'react';
import { Box, Button, Drawer } from '@mui/material';
import Info from './Info';
import type { SummaryProps } from './ScoreSummary';
export default function InfoMobile(props: SummaryProps) {
  const [open, setOpen] = useState(false);
  return <><Button onClick={() => setOpen(true)}>查看本週摘要</Button>
    <Drawer open={open} anchor="bottom" onClose={() => setOpen(false)}>
      <Box sx={{ p: 3 }}><Info {...props} /><Button onClick={() => setOpen(false)} sx={{ mt: 2 }}>關閉摘要</Button></Box>
    </Drawer></>;
}
