package org.example.backend.util;

import java.util.concurrent.Semaphore;

public final class ImageGate {

    private static final Semaphore SLOTS = new Semaphore(2);

    private ImageGate() {
    }

    public static byte[] compress(byte[] image, int maxSize) throws Exception {
        SLOTS.acquire();
        try {
            return ImageCompressor.toJpegUnder(image, maxSize);
        } finally {
            SLOTS.release();
        }
    }
}