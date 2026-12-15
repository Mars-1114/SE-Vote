export interface Presenter { presenterId: string; presenterName: string; presentOrder: number }
export type WeekMode = 'VOTING' | 'ROLL_CALL' | 'NO_CLASS';
export interface Submission { reviewerId: string; week: number; bestPresenterId: string | null; worstPresenterId: string | null; comment: string; submissionDateTime: string }
export interface WeeklyContext { week: number; mode: WeekMode; reviewer: { reviewerId: string; isQualified: boolean }; canSubmit: boolean; presenters: Presenter[]; submission: Submission | null }
