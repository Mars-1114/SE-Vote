package com.isslab.se_form_backend.web.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import java.io.IOException;
import java.util.List;
import java.util.Map;

public final class AccountErrors {
    private AccountErrors() { }

    public static Map<String, Object> body(String code, String message, List<Map<String, Object>> details) {
        String localized = switch (code) {
            case "INVALID_REQUEST" -> "請求內容不符合規定。";
            case "INVALID_CSV" -> "名單 CSV 格式不正確。";
            case "UNAUTHENTICATED" -> "登入資訊無效，請重新登入。";
            case "FORBIDDEN" -> "您沒有執行此操作的權限。";
            case "REVIEWER_DISQUALIFIED" -> "您已失去評分資格。";
            case "NOT_FOUND" -> "找不到指定的資料。";
            case "METHOD_NOT_ALLOWED" -> "此網址不支援這個請求方式。";
            case "DUPLICATE_STUDENT" -> "學號重複，名單未匯入。";
            case "STUDENT_IN_USE" -> "學生已有課程紀錄，無法刪除。";
            case "PRESENTER_LIMIT_EXCEEDED" -> "每週最多只能登記四位報告者。";
            case "NO_CLASS" -> "本週沒有課程，無法提交。";
            case "INVALID_BALLOT" -> "請選擇本週有效且不同的最佳與最差報告者；點名時兩個選項都必須為空值。";
            case "OVERRIDE_NOT_ELIGIBLE" -> "此評分結果不符合助教覆寫的條件。";
            case "GRADING_NOT_READY" -> "尚未完成本週評分者成績計算。";
            case "EXPORT_FAILED" -> "匯出失敗，請洽助教。";
            default -> "系統處理失敗，請洽助教。";
        };
        var localizedDetails = details.stream().map(detail -> {
            Map<String, Object> copy = new java.util.LinkedHashMap<>(detail);
            if (copy.containsKey("reason")) copy.put("reason", reason(String.valueOf(copy.get("reason"))));
            return copy;
        }).toList();
        return Map.of("error", Map.of("code", code, "message", localized, "details", localizedDetails));
    }

    private static String reason(String value) {
        return switch (value) {
            case "unknown or read-only field" -> "包含未知或唯讀欄位。";
            case "must be a JSON object" -> "必須提供 JSON 物件。";
            case "must be a JSON boolean", "must be a boolean" -> "必須使用布林值 true 或 false。";
            case "must be a non-null string" -> "必須提供非空值的文字。";
            case "must not be blank" -> "不得留白。";
            case "must not exceed 255 characters" -> "不得超過 255 個字元。";
            case "must not exceed 200 UTF-16 code units" -> "不得超過 200 個 UTF-16 字元單位。";
            case "must be a positive JSON integer" -> "必須提供正整數，不接受文字或小數。";
            case "must use positive decimal integer syntax", "must be a positive 32-bit integer", "must be a positive integer" -> "必須提供有效的正整數週次。";
            case "this operation accepts no body" -> "此操作不接受請求內容。";
            case "unsupported export kind" -> "不支援此匯出種類。";
            case "only true is accepted" -> "只接受 leave=true 的請假核准。";
            case "only 100 is accepted" -> "覆寫成績只接受 100。";
            case "must be an array" -> "必須提供陣列。";
            case "must identify an in-service student" -> "報告者必須是在職專班學生。";
            case "positive order and unique IDs required" -> "報告順序必須為正整數，同一批次不得有重複學號。";
            case "student already exists", "duplicate ID in file" -> "學號重複。";
            case "must differ from bestPresenterId" -> "最佳與最差報告者必須不同。";
            case "must identify a participating presenter in this week" -> "必須選擇本週出席的報告者。";
            case "must be explicitly null in roll call" -> "點名模式必須明確填入 null。";
            default -> "欄位內容不符合規定，請檢查型別、必填值、長度及重複資料。";
        };
    }

    public static void write(ObjectMapper mapper, HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getWriter(), body(code, message, List.of()));
    }
}
