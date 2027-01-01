package org.example.backend.util;

import java.io.IOException;
import java.util.concurrent.Semaphore;

public final class ImageGate {

    private static final Semaphore SLOTS = new Semaphore(1);

    private ImageGate() {
    }

    public static byte[] compress(byte[] image, int maxSize) throws IOException {
        SLOTS.acquireUninterruptibly();
        try {
            return ImageCompressor.toJpegUnder(image, maxSize);
        } finally {
            SLOTS.release();
        }
    }

    public static byte[] thumbnail(byte[] image) throws IOException {
        SLOTS.acquireUninterruptibly();
        try {
            return ImageCompressor.toThumbnail(image);
        } finally {
            SLOTS.release();
        }
    }
}