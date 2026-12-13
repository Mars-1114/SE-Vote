// import * as React from 'react';
import { useColorScheme } from '@mui/material/styles';
import MenuItem from '@mui/material/MenuItem';
import Select, { SelectProps } from '@mui/material/Select';

export default function ColorModeSelect(props: SelectProps) {
    const { mode, setMode } = useColorScheme();
    if (!mode) {
        return null;
    }
    return (
        <Select
            value={mode}
            onChange={(event) =>
                setMode(event.target.value as 'system' | 'light' | 'dark')
            }
            SelectDisplayProps={{
                'aria-label': '顯示模式',
                // eslint-disable-next-line @typescript-eslint/ban-ts-comment
                // @ts-expect-error
                'data-screenshot': 'toggle-mode',
            }}
            {...props}
        >
            <MenuItem value="system">跟隨系統</MenuItem>
            <MenuItem value="light">淺色模式</MenuItem>
            <MenuItem value="dark">深色模式</MenuItem>
        </Select>
    );
}