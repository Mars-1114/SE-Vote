import * as React from 'react';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import Drawer from '@mui/material/Drawer';
import IconButton from '@mui/material/IconButton';
import CloseIcon from '@mui/icons-material/Close';
import ExpandMoreRoundedIcon from '@mui/icons-material/ExpandMoreRounded';
import Info from './Info';

interface InfoProps {
    count: { A: number; B: number ; C: number };
    maxRatings: { A: number; B: number ; C: number };
    week: string;
}

export default function InfoMobile({ count, maxRatings, week }: InfoProps) {
    const [open, setOpen] = React.useState(false);

    const toggleDrawer = (newOpen: boolean) => () => {
        setOpen(newOpen);
    };

    const DrawerList = (
        <Box sx={{ width: 'auto', px: 3, pb: 3, pt: 8 }} role="presentation">
            <IconButton
                aria-label="關閉評分摘要"
                onClick={toggleDrawer(false)}
                sx={{ position: 'absolute', right: 8, top: 8 }}
            >
                <CloseIcon />
            </IconButton>
            <Info count={count} maxRatings={maxRatings} week={week}/>
        </Box>
    );

    return (
        <div>
            <Button
                variant="text"
                endIcon={<ExpandMoreRoundedIcon />}
                onClick={toggleDrawer(true)}
            >
                查看詳細資訊
            </Button>
            <Drawer
                open={open}
                anchor="top"
                onClose={toggleDrawer(false)}
                sx={{
                    top: 'var(--template-frame-height, 0px)',
                    zIndex: '5000'
                }}
                slotProps={{
                    paper: {
                        sx: {
                            backgroundColor: 'hsla(0, 0%, 0%, 0.9)',
                        }
                    }
                }}
            >
                {DrawerList}
            </Drawer>
        </div>
    );
}