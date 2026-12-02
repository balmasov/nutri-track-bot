package com.nutritrack.bot.support;

import com.nutritrack.bot.barcode.TelegramFileDownloader;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Fake Telegram file storage: tests register bytes under a file_id, the bot "downloads" them from here. */
public class FakeTelegramFiles implements TelegramFileDownloader {

    private final Map<String, byte[]> files = new ConcurrentHashMap<>();

    public void put(String fileId, byte[] bytes) {
        files.put(fileId, bytes);
    }

    @Override
    public byte[] download(String fileId, long maxBytes) throws IOException {
        byte[] bytes = files.get(fileId);
        if (bytes == null) {
            throw new IOException("No such file " + fileId);
        }
        if (bytes.length > maxBytes) {
            throw new IOException("File is larger than " + maxBytes + " bytes");
        }
        return bytes;
    }
}
