package com.nutritrack.bot.barcode;

import org.telegram.telegrambots.bots.DefaultAbsSender;
import org.telegram.telegrambots.meta.api.methods.GetFile;
import org.telegram.telegrambots.meta.api.objects.File;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import java.io.IOException;
import java.io.InputStream;

/** {@code getFile} + download through the Bot API sender; the bytes stay in memory (photos are never stored). */
public class BotApiFileDownloader implements TelegramFileDownloader {

    private final DefaultAbsSender sender;

    public BotApiFileDownloader(DefaultAbsSender sender) {
        this.sender = sender;
    }

    @Override
    public byte[] download(String fileId, long maxBytes) throws IOException {
        try {
            File file = sender.execute(new GetFile(fileId));
            if (file.getFileSize() != null && file.getFileSize() > maxBytes) {
                throw new IOException("File is " + file.getFileSize() + " bytes, limit " + maxBytes);
            }
            try (InputStream in = sender.downloadFileAsStream(file)) {
                byte[] bytes = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8, maxBytes + 1));
                if (bytes.length > maxBytes) {
                    throw new IOException("File is larger than " + maxBytes + " bytes");
                }
                return bytes;
            }
        } catch (TelegramApiException e) {
            throw new IOException("Telegram getFile/download failed: " + e.getMessage(), e);
        }
    }
}
