package com.nutritrack.bot.barcode;

import java.io.IOException;

/**
 * Downloads a file a user sent (photo, image document) by its Telegram {@code file_id}, into memory.
 * Abstracted so that tests feed local bytes; with {@code bot.mode=none} nothing can be downloaded.
 */
public interface TelegramFileDownloader {

    /**
     * @param maxBytes larger files are refused (Telegram's getFile allows up to 20 MB)
     * @throws IOException when the file cannot be fetched or is larger than {@code maxBytes}
     */
    byte[] download(String fileId, long maxBytes) throws IOException;
}
