package com.isslab.se_form_backend.audit;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class SafeLogLayoutTest {
    @Test void frameworkMessagesAndThrowablePayloadsAreNotWrittenButSafeStackMetadataIsRetained() {
        var event = new LoggingEvent(); event.setTimeStamp(0); event.setLevel(Level.ERROR);
        event.setLoggerName("org.hibernate.engine.jdbc.spi.SqlExceptionHelper");
        event.setMessage("SQL password=SECRET token=TOKEN comment=RAW");
        event.setThrowableProxy(new ThrowableProxy(new IllegalStateException("private-password")));
        String logged = new SafeLogLayout().doLayout(event);
        assertThat(logged).contains("1970-01-01T08:00:00.000+08:00", "ERROR", "IllegalStateException", "SafeLogLayoutTest");
        assertThat(logged).doesNotContain("SECRET", "TOKEN", "RAW", "private-password");
    }
}
