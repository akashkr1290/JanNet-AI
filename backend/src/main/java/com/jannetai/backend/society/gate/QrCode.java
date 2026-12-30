package com.jannetai.backend.society.gate;

import java.nio.charset.StandardCharsets;

/**
 * A small QR code maker (ISO 18004: bytes, error correction M, versions 1 to 3,
 * at most 42 bytes), enough for a visitor code and a round point. Written here
 * because the whole need is one short text; tested by reading the result back.
 */
public final class QrCode {

    private static final int[] DATA = {16, 28, 44};
    private static final int[] CHECK = {10, 16, 26};
    /** Format bits for error correction M and mask 0. */
    private static final int FORMAT = 0b101010000010010;

    private QrCode() {
    }

    /** The dark squares, without the quiet zone. */
    public static boolean[][] squares(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int v = 0;
        while (v < DATA.length && bytes.length > DATA[v] - 2) {
            v++;
        }
        if (v == DATA.length) {
            throw new IllegalArgumentException("Too long for this QR code");
        }
        int[] words = words(bytes, DATA[v], CHECK[v]);
        int size = 21 + 4 * v;
        boolean[][] dark = new boolean[size][size];
        boolean[][] fixed = new boolean[size][size];
        finder(dark, fixed, 0, 0);
        finder(dark, fixed, size - 7, 0);
        finder(dark, fixed, 0, size - 7);
        if (v > 0) {
            int c = size - 7;
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    set(dark, fixed, c + x, c + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
                }
            }
        }
        for (int i = 8; i < size - 8; i++) {
            set(dark, fixed, i, 6, i % 2 == 0);
            set(dark, fixed, 6, i, i % 2 == 0);
        }
        format(dark, fixed, size);
        fill(dark, fixed, size, words);
        return dark;
    }

    /** As an SVG with a white border of 4 squares. */
    public static String svg(String text, String title) {
        boolean[][] dark = squares(text);
        int side = dark.length + 8;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < dark.length; y++) {
            for (int x = 0; x < dark.length; x++) {
                if (dark[y][x]) {
                    path.append('M').append(x + 4).append(' ').append(y + 4).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + side + " " + side
                + "\" role=\"img\" aria-label=\"" + title + "\" shape-rendering=\"crispEdges\"><rect width=\"" + side
                + "\" height=\"" + side + "\" fill=\"#fff\"/><path fill=\"#000\" d=\"" + path + "\"/></svg>";
    }

    private static void set(boolean[][] dark, boolean[][] fixed, int x, int y, boolean value) {
        dark[y][x] = value;
        fixed[y][x] = true;
    }

    /** A corner square with its white border. */
    private static void finder(boolean[][] dark, boolean[][] fixed, int left, int top) {
        for (int y = -1; y <= 7; y++) {
            for (int x = -1; x <= 7; x++) {
                int px = left + x;
                int py = top + y;
                if (px >= 0 && py >= 0 && px < dark.length && py < dark.length) {
                    int ring = Math.max(Math.abs(x - 3), Math.abs(y - 3));
                    set(dark, fixed, px, py, ring != 2 && ring != 4);
                }
            }
        }
    }

    private static void format(boolean[][] dark, boolean[][] fixed, int size) {
        for (int i = 0; i < 15; i++) {
            boolean bit = (FORMAT >> i & 1) == 1;
            if (i < 6) {
                set(dark, fixed, 8, i, bit);
            } else if (i < 8) {
                set(dark, fixed, 8, i + 1, bit);
            } else if (i == 8) {
                set(dark, fixed, 7, 8, bit);
            } else {
                set(dark, fixed, 14 - i, 8, bit);
            }
            if (i < 8) {
                set(dark, fixed, size - 1 - i, 8, bit);
            } else {
                set(dark, fixed, 8, size - 15 + i, bit);
            }
        }
        set(dark, fixed, 8, size - 8, true);
    }

    /** Two columns at a time from the right, up and down, skipping the fixed squares; mask 0. */
    private static void fill(boolean[][] dark, boolean[][] fixed, int size, int[] words) {
        int bit = 0;
        boolean up = true;
        for (int right = size - 1; right > 0; right -= 2) {
            if (right == 6) {
                right--;
            }
            for (int i = 0; i < size; i++) {
                int y = up ? size - 1 - i : i;
                for (int x = right; x > right - 2; x--) {
                    if (fixed[y][x]) {
                        continue;
                    }
                    boolean value = bit < words.length * 8 && (words[bit / 8] >> (7 - bit % 8) & 1) == 1;
                    bit++;
                    dark[y][x] = value ^ (x + y) % 2 == 0;
                }
            }
            up = !up;
        }
    }

    /** Mode, length, bytes and padding, then the error correction words. */
    private static int[] words(byte[] bytes, int dataWords, int checkWords) {
        int[] all = new int[dataWords + checkWords];
        int[] data = new int[dataWords];
        data[0] = 0b0100 << 4 | bytes.length >> 4;
        data[1] = (bytes.length & 15) << 4;
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 255;
            data[i + 1] |= b >> 4;
            data[i + 2] = (b & 15) << 4;
        }
        for (int i = bytes.length + 2, pad = 0; i < dataWords; i++, pad++) {
            data[i] = pad % 2 == 0 ? 0xEC : 0x11;
        }
        int[] generator = {1};
        for (int i = 0, root = 1; i < checkWords; i++, root = times(root, 2)) {
            int[] next = new int[generator.length + 1];
            for (int j = 0; j < generator.length; j++) {
                next[j] ^= generator[j];
                next[j + 1] ^= times(generator[j], root);
            }
            generator = next;
        }
        int[] rest = java.util.Arrays.copyOf(data, dataWords + checkWords);
        for (int i = 0; i < dataWords; i++) {
            int factor = rest[i];
            for (int j = 0; j < generator.length; j++) {
                rest[i + j] ^= times(generator[j], factor);
            }
        }
        System.arraycopy(data, 0, all, 0, dataWords);
        System.arraycopy(rest, dataWords, all, dataWords, checkWords);
        return all;
    }

    /** Product in the field QR codes use (x^8 + x^4 + x^3 + x^2 + 1). */
    private static int times(int a, int b) {
        int result = 0;
        for (int x = a, y = b; y != 0; y >>= 1) {
            if ((y & 1) == 1) {
                result ^= x;
            }
            x = x << 1 ^ (x & 128) / 128 * 0x11D;
        }
        return result;
    }
}
