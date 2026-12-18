package com.nutritrack.bot.appapi.relay;

/** The mailbox quota: a message is stored only if the mailbox stays within both limits with it. */
final class QuotaCheck {

    private QuotaCheck() {
    }

    /**
     * @param usage       what the mailbox holds now
     * @param size        bytes of the new message
     * @param maxMessages most messages a mailbox may hold
     * @param maxBytes    most bytes a mailbox may hold
     */
    static boolean fits(RelayRepository.Usage usage, long size, int maxMessages, long maxBytes) {
        return usage.messages() + 1 <= maxMessages && usage.bytes() + size <= maxBytes;
    }
}
