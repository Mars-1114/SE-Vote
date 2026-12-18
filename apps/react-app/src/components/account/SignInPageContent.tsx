import Stack from '@mui/material/Stack';
import Typography from '@mui/material/Typography';
import LoginIcon from '@mui/icons-material/Login';
import PersonAddAlt1 from '@mui/icons-material/PersonAddAlt1';
import ManageSearchIcon from '@mui/icons-material/ManageSearch';
import LockResetIcon from '@mui/icons-material/LockReset';

const items = [
    {
        icon: <LoginIcon sx={{ color: 'text.secondary' }} />,
        title: '請先登入',
        description: '投票前請先登入系統，以確保身分驗證與紀錄儲存。',
    },
    {
        icon: <PersonAddAlt1 sx={{ color: 'text.secondary' }} />,
        title: '第一次使用嗎？',
        description: '請以學號為帳號登入，預設密碼為 000000。',
    },
    {
        icon: <LockResetIcon sx={{ color: 'text.secondary' }} />,
        title: '更改密碼',
        description: '首次登入或重設密碼後，須先更改密碼並重新登入，才能投票或點名。',
    },
    {
        icon: <ManageSearchIcon sx={{ color: 'text.secondary' }} />,
        title: '評分審核機制',
        description: '請依報告表現選出最佳與最差報告者，其餘自動列為 B；點名模式無須投票。',
    },
];

export default function SignInPageContent() {
    return (
        <Stack
            sx={{ flexDirection: 'column', alignSelf: 'center', gap: 4, maxWidth: 450 }}
        >
            {items.map((item, index) => (
                <Stack key={index} direction="row" sx={{ gap: 2 }}>
                    {item.icon}
                    <div>
                        <Typography gutterBottom sx={{ fontWeight: 'medium' }}>
                            {item.title}
                        </Typography>
                        <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                            {item.description}
                        </Typography>
                    </div>
                </Stack>
            ))}
        </Stack>
    );
}
