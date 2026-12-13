import { useEffect, useState } from 'react';
import Stack from '@mui/material/Stack';
import ColorModeSelect from '../../shared-theme/ColorModeSelect.tsx';
import SignInCard from './SignInCard.tsx';
import SignInPageContent from './SignInPageContent.tsx';
import {Typography} from "@mui/material";
import BackgroundWrapper from "../BackgroundWrpper.tsx";
import api from '../../lib/axios';

export default function SignIn() {
    const [semesterYear, setSemesterYear] = useState<number | null>(null);

    useEffect(() => {
        const controller = new AbortController();
        api.get<{ year: number }>('/api/info/semester', { signal: controller.signal })
            .then(({ data }) => {
                if (Number.isInteger(data.year) && data.year > 0) setSemesterYear(data.year);
            })
            .catch(() => {
                // 無法取得設定時僅顯示校名，不使用固定年份或目前年份代替。
            });
        return () => controller.abort();
    }, []);

    return (
            <BackgroundWrapper>
                <ColorModeSelect sx={{position: 'fixed', top: '1rem', right: '1rem', zIndex: 4000}}/>
                <Stack
                    component="main"
                    sx={(theme) => ({
                        minHeight: '100vh',
                        justifyContent: 'center',
                        alignItems: 'flex-start',
                        [theme.breakpoints.down('md')]: {
                            paddingTop: '80px',
                            mx: '2rem',
                        },
                    })}

                >
                    <Stack
                        direction={{xs: 'column-reverse', md: 'row'}}
                        spacing={{xs: 4, sm: 8}}
                        alignItems="center"
                        justifyContent="center"
                        sx={(theme) => ({
                            [theme.breakpoints.down('md')]: {
                                marginBottom: '2rem',
                            },
                        })}
                    >
                        <SignInCard/>

                        <Stack spacing={{xs: 4, sm: 10}} alignItems="center">
                            <Stack alignItems="start">
                                <Typography variant="h2" textAlign="start">
                                    NCU{semesterYear !== null ? ` ${semesterYear}` : ''}
                                </Typography>
                                <Typography variant="h1" textAlign="start">
                                    軟體工程
                                </Typography>
                            </Stack>
                            <SignInPageContent/>
                        </Stack>
                    </Stack>
                </Stack>
            </BackgroundWrapper>
    );

}
