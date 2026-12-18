
import Button from '@mui/material/Button';
import Dialog from '@mui/material/Dialog';
import DialogActions from '@mui/material/DialogActions';
import DialogContent from '@mui/material/DialogContent';
import DialogContentText from '@mui/material/DialogContentText';
import DialogTitle from '@mui/material/DialogTitle';



interface ForgotPasswordProps {
    open: boolean;
    handleClose: () => void;
    email: string;
}

export default function ForgotPassword({ open, handleClose, email }: ForgotPasswordProps) {
    return (
        <Dialog
            open={open}
            onClose={handleClose}
            slotProps={{
                paper: {
                    sx: { backgroundImage: 'none' },
                },
            }}
        >
            <DialogTitle><span>📧 重設密碼 </span></DialogTitle>
            <DialogContent
                sx={{ display: 'flex', flexDirection: 'column', gap: 2, width: '100%' }}
            >
                <DialogContentText>
                    請使用名冊上的電子郵件信箱聯絡助教，註明學號。助教確認帳號歸屬後會協助重設密碼：
                    {email}
                </DialogContentText>
            </DialogContent>
            <DialogActions sx={{ pb: 3, px: 3 }}>
                <Button onClick={handleClose}>確定</Button>
            </DialogActions>
        </Dialog>
    );
}
