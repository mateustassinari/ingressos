package br.com.ingressos.telemetry;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.Severity;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;

/**
 * Envia uma cópia de cada linha do registro, ligada ao rastro do que estava acontecendo (ADR 15). O terminal continua
 * recebendo tudo como antes. É a única saída dos registros: toda linha passa pelo {@link SafeText}.
 *
 * <p>Não segura quem escreve: o envio é feito à parte, em lotes, e o que não couber na espera é descartado.
 */
final class LogShipping extends UnsynchronizedAppenderBase<ILoggingEvent> implements InitializingBean, DisposableBean {

    /** Quem envia não pode registrar por aqui a própria falha: cada erro de envio geraria outro envio. */
    private static final String[] SENDERS = {"io.opentelemetry.", "io.micrometer.registry.otlp."};

    private final io.opentelemetry.api.logs.Logger destination;

    LogShipping(OpenTelemetry telemetry) {
        this.destination = telemetry.getLogsBridge().get("br.com.ingressos.telemetry");
        setName("telemetry");
    }

    @Override
    public void afterPropertiesSet() {
        // Em outro sistema de registro, nada a fazer: os serviços usam o Logback do Spring Boot.
        if (LoggerFactory.getILoggerFactory() instanceof LoggerContext logback) {
            setContext(logback);
            start();
            root(logback).addAppender(this);
        }
    }

    @Override
    public void destroy() {
        if (getContext() instanceof LoggerContext logback) {
            root(logback).detachAppender(this);
        }
        stop();
    }

    @Override
    protected void append(ILoggingEvent line) {
        for (String sender : SENDERS) {
            if (line.getLoggerName().startsWith(sender)) {
                return;
            }
        }
        LogRecordBuilder copy = destination.logRecordBuilder()
                .setTimestamp(line.getInstant())
                .setSeverity(severity(line.getLevel()))
                .setSeverityText(line.getLevel().toString())
                .setAttribute("logger", line.getLoggerName())
                .setBody(SafeText.mask(line.getFormattedMessage()));
        if (line.getThrowableProxy() instanceof ThrowableProxy failure) {
            Throwable error = failure.getThrowable();
            copy.setAttribute("exception.type", error.getClass().getName())
                    .setAttribute("exception.stacktrace", SafeText.stackTrace(error));
        }
        copy.emit();
    }

    private static Logger root(LoggerContext logback) {
        return logback.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    private static Severity severity(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> Severity.ERROR;
            case Level.WARN_INT -> Severity.WARN;
            case Level.INFO_INT -> Severity.INFO;
            case Level.DEBUG_INT -> Severity.DEBUG;
            default -> Severity.TRACE;
        };
    }
}
