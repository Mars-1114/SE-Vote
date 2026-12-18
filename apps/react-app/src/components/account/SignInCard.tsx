import * as React from 'react';
import {useLocation, useNavigate} from 'react-router-dom';
import Box from '@mui/material/Box';
import Button from '@mui/material/Button';
import FormLabel from '@mui/material/FormLabel';
import FormControl from '@mui/material/FormControl';
import Link from '@mui/material/Link';

import Typography from '@mui/material/Typography';

import api, { apiError } from '../../lib/axios';
import {ROUTES} from '../../constants/routes';

import ForgotPassword from './ForgotPassword.tsx';

import OutlinedInput from "@mui/material/OutlinedInput";
import {Alert, FormHelperText} from "@mui/material";
import InputAdornment from "@mui/material/InputAdornment";
import IconButton from "@mui/material/IconButton";
import VisibilityOff from "@mui/icons-material/VisibilityOff";
import Visibility from "@mui/icons-material/Visibility";
import Stack from "@mui/material/Stack";
import SidePageWrapper from "../SidePageWrapper.tsx";
import {useAuth} from "../../context/AuthContext.tsx";
import {useEffect} from "react";

export default function SignInCard() {
    const navigate = useNavigate();
    const { state } = useLocation();
    const [usernameError, setUsernameError] = React.useState(false);
    const [usernameErrorMessage, setUsernameErrorMessage] = React.useState('');
    const [passwordError, setPasswordError] = React.useState(false);
    const [passwordErrorMessage, setPasswordErrorMessage] = React.useState('');
    const [open, setOpen] = React.useState(state?.showPasswordHelp === true);

    useEffect(() => {
        getTAEmail();
    }, [])

    const handleClickOpen = () => {
        setOpen(true);
    };

    const handleClose = () => {
        setOpen(false);
    };

    const validateInputs = () => {
        const username = document.getElementById('username') as HTMLInputElement;
        const password = document.getElementById('password') as HTMLInputElement;

        let isValid = true;

        if (!username.value.trim()) {
            setUsernameError(true);
            setUsernameErrorMessage('請輸入學號或管理員帳號');
            isValid = false;
        } else {
            setUsernameError(false);
            setUsernameErrorMessage('');
        }

        if (!password.value || password.value.length < 6) {
            setPasswordError(true);
            setPasswordErrorMessage('密碼至少 6 碼');
            isValid = false;
        } else {
            setPasswordError(false);
            setPasswordErrorMessage('');
        }

        return isValid;
    };

    const [showPassword, setShowPassword] = React.useState(false);

    const handleClickShowPassword = () => setShowPassword((show) => !show);
    const handleMouseDownPassword = (event: React.MouseEvent<HTMLButtonElement>) => {
        event.preventDefault();
    };
    const handleMouseUpPassword = (event: React.MouseEvent<HTMLButtonElement>) => {
        event.preventDefault();
    };

    const { setToken, setName, logout } = useAuth();
    const [loginError, setLoginError] = React.useState('');
    const [submitting, setSubmitting] = React.useState(false);

    const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
        event.preventDefault();

        if (!validateInputs() || submitting) return;
        setLoginError('');
        setSubmitting(true);

        const data = new FormData(event.currentTarget);
        const username = data.get('username') as string;
        const password = data.get('password') as string;

        try {
            const res = await api.post<{token: string; mustChangePassword: boolean}>('/api/auth/login', {username, password});
            setToken(res.data.token, res.data.mustChangePassword);
            const me = await api.get('/api/auth/me');
            setName(me.data.name ?? me.data.username);

            navigate(res.data.mustChangePassword ? ROUTES.CHANGE_PASSWORD : ROUTES.FORM, { replace: true });
        } catch (error) {
            logout();
            setLoginError(apiError(error));
        } finally { setSubmitting(false); }
    };

    const [email, setTAEmail] = React.useState('');

    const getTAEmail = async () => {
        try {
            const res = await api.get('/api/info/email/ta');
            setTAEmail(res.data.email);
        } catch (err) {
            console.error(err)
        }
    };

    return (
        <SidePageWrapper variant="outlined">
            <Stack direction="column">
                <Typography
                    component="h1"
                    variant="h4"
                    sx={{width: '100%', fontSize: 'clamp(2rem, 10vw, 2.15rem)'}}
                >
                    歡迎使用！
                </Typography>
                <Typography component="p" variant="body2" sx={{mb: '0.5rem'}}>
                    請先登入，為本週報告的同學評分。
                </Typography>
            </Stack>
            <Box
                component="form"
                onSubmit={handleSubmit}
                noValidate
                sx={{display: 'flex', flexDirection: 'column', width: '100%', gap: 5}}
            >
                <Stack direction="column" spacing={2.5}>
                    <FormControl error={usernameError}>
                        <FormLabel htmlFor="username">學號</FormLabel>
                        <OutlinedInput
                            id="username"
                            name="username"
                            placeholder="請輸入學號"
                            autoComplete="username"
                            autoFocus
                            required
                            fullWidth
                            color={usernameError ? 'error' : 'primary'}
                        />
                        {usernameError && (
                            <FormHelperText>{usernameErrorMessage}</FormHelperText>
                        )}
                    </FormControl>
                    <FormControl error={passwordError}>
                        <Box sx={{display: 'flex', justifyContent: 'space-between'}}>
                            <FormLabel htmlFor="password">密碼</FormLabel>
                            <Link
                                component="button"
                                type="button"
                                onClick={handleClickOpen}
                                variant="body2"
                                sx={{alignSelf: 'baseline'}}
                            >
                                忘記密碼？
                            </Link>
                        </Box>
                        <OutlinedInput
                            name="password"
                            placeholder="••••••"
                            type={showPassword ? 'text' : 'password'}
                            id="password"
                            autoComplete="current-password"
                            required
                            fullWidth
                            color={passwordError ? 'error' : 'primary'}
                            endAdornment={
                                <InputAdornment position="end">
                                    <IconButton
                                        aria-label={showPassword ? '隱藏密碼' : '顯示密碼'}
                                        onClick={handleClickShowPassword}
                                        onMouseDown={handleMouseDownPassword}
                                        onMouseUp={handleMouseUpPassword}
                                        edge="end"
                                    >
                                        {showPassword ? <VisibilityOff/> : <Visibility/>}
                                    </IconButton>
                                </InputAdornment>
                            }
                        />
                        {passwordError && (
                            <FormHelperText>{passwordErrorMessage}</FormHelperText>
                        )}
                    </FormControl>
                </Stack>
                {loginError && <Alert severity="error">{loginError}</Alert>}
                <ForgotPassword open={open} handleClose={handleClose} email={email}/>
                <Button type="submit" disabled={submitting} fullWidth variant="contained" sx={{mt: '0.5rem'}}>
                    登入
                </Button>
            </Box>
        </SidePageWrapper>
    );
}
