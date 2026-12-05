package com.nutritrack.bot.export;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * {@code export.*}: data export (prompt 08 B).
 *
 * @param maxFileSize upper bound of one exported file. Telegram bots may upload documents up to 50 MB; a larger
 *                    export is split into several files ("parts") that each stay below this size
 * @param fetchSize   rows fetched per round trip while streaming a history from PostgreSQL
 */
@ConfigurationProperties(prefix = "export")
public record ExportProperties(@DefaultValue("45MB") DataSize maxFileSize, @DefaultValue("500") int fetchSize) {

    /** The Bot API's upload limit for documents. */
    public static final DataSize TELEGRAM_UPLOAD_LIMIT = DataSize.ofMegabytes(50);

    public ExportProperties {
        if (maxFileSize.toBytes() > TELEGRAM_UPLOAD_LIMIT.toBytes()) {
            throw new IllegalArgumentException("export.max-file-size must not exceed the Telegram upload limit of 50MB");
        }
        if (maxFileSize.toBytes() < 16 * 1024) {
            throw new IllegalArgumentException("export.max-file-size must be at least 16KB");
        }
    }
}
