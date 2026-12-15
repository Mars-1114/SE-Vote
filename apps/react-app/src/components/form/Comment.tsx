import { Stack, TextField, Typography } from '@mui/material';
export const MAX_COMMENT_LENGTH = 200;
export default function Comment({ comment, onCommentChange }: { comment: string; onCommentChange: (value: string) => void }) {
  return <Stack spacing={2}>
    <Typography>對本週課程或報告有什麼心得與回饋嗎？歡迎留言。</Typography>
    <TextField id="weekly-comment" label="留言（選填）" multiline minRows={3} fullWidth value={comment}
      onChange={event => onCommentChange(event.target.value)} helperText={comment.length + '/' + MAX_COMMENT_LENGTH + ' 個字元'}
      slotProps={{ htmlInput: { maxLength: MAX_COMMENT_LENGTH } }} />
  </Stack>;
}
