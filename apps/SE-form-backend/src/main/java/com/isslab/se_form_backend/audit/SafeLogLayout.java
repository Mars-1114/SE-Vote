package com.isslab.se_form_backend.audit;

import ch.qos.logback.classic.spi.*;
import ch.qos.logback.core.LayoutBase;
import java.time.*;
import java.time.format.DateTimeFormatter;

/** Framework exception messages may embed SQL values/secrets: output diagnostic metadata only. */
public class SafeLogLayout extends LayoutBase<ILoggingEvent> {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.ofHours(8));
    @Override public String doLayout(ILoggingEvent event) {
        String prefix = TIME.format(Instant.ofEpochMilli(event.getTimeStamp())) + " " + event.getLevel() + " " + event.getLoggerName() + " ";
        if (event.getLoggerName().equals(WorkflowErrorReporter.class.getName())) return prefix + event.getFormattedMessage() + System.lineSeparator();
        StringBuilder diagnostic = new StringBuilder("framework-event");
        var cause = event.getThrowableProxy();
        for (int depth = 0; cause != null && depth < 6; depth++, cause = cause.getCause()) {
            diagnostic.append(" cause=").append(cause.getClassName());
            var frames = cause.getStackTraceElementProxyArray();
            if (frames != null) for (int i = 0; i < Math.min(15, frames.length); i++) diagnostic.append(" ").append(frames[i].getStackTraceElement());
        }
        return prefix + diagnostic + System.lineSeparator();
    }
}
