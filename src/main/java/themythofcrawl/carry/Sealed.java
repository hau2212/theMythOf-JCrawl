package themythofcrawl.carry;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * V_16.13 (P3): a file only readable with its password. The key comes from the password by PBKDF2 (HMAC-SHA-256); the content is
 * AES-256-GCM in blocks of 1 MB, each with its number and whether it is the last one, so a changed, cut or re-ordered file is
 * never read as a good one. Everything is in the JDK.
 */
public final class Sealed {
    static final byte[] MAGIC = "JCRAWL01".getBytes(StandardCharsets.US_ASCII);
    static final int ITERATIONS = 600_000;
    /** More would only make a stranger's file keep this computer busy. */
    static final int MAX_ITERATIONS = 5_000_000;
    static final int BLOCK = 1 << 20;
    static final int TAG = 16;
    public static final int MIN_PASSWORD = 8;

    /** The password is not the one of the file. */
    public static final class WrongPassword extends IOException {
        private static final long serialVersionUID = 1L;

        WrongPassword() {
            super("Sai mật khẩu.");
        }
    }

    /** Not a .jcrawl file, or not all of it. */
    public static final class Damaged extends IOException {
        private static final long serialVersionUID = 1L;

        Damaged(String why) {
            super(why);
        }
    }

    private Sealed() {
    }

    private record Head(byte[] raw, byte[] salt, int iterations, byte[] prefix, byte[] check) {
        static final int SIZE = 8 + 16 + 4 + 7 + 8;
    }

    private static SecretKeySpec key(char[] password, byte[] salt, int iterations) {
        // the same word typed on another keyboard: one form for accented letters
        char[] pw = Normalizer.normalize(new String(password), Normalizer.Form.NFC).toCharArray();
        PBEKeySpec spec = new PBEKeySpec(pw, salt, iterations, 256);
        try {
            return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(), "AES");
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
            Arrays.fill(pw, '\0');
        }
    }

    /** Tells a wrong password from a damaged file. */
    private static byte[] check(SecretKeySpec key) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(key);
            return Arrays.copyOf(m.doFinal("JCrawl: kiem tra mat khau".getBytes(StandardCharsets.US_ASCII)), 8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Cipher cipher(int mode, SecretKeySpec key, Head h, int no, boolean last) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, key, new GCMParameterSpec(TAG * 8, ByteBuffer.allocate(12).put(h.prefix()).putInt(no).put((byte) (last ? 1 : 0)).array()));
        c.updateAAD(h.raw());
        return c;
    }

    /** Closing it finishes the file: without that the file does not open. */
    public static OutputStream write(OutputStream to, char[] password) throws IOException {
        SecureRandom rnd = new SecureRandom();
        byte[] salt = new byte[16];
        byte[] prefix = new byte[7];
        rnd.nextBytes(salt);
        rnd.nextBytes(prefix);
        SecretKeySpec key = key(password, salt, ITERATIONS);
        byte[] raw = ByteBuffer.allocate(Head.SIZE).put(MAGIC).put(salt).putInt(ITERATIONS).put(prefix).put(check(key)).array();
        Head h = new Head(raw, salt, ITERATIONS, prefix, check(key));
        to.write(raw);
        return new OutputStream() {
            private final byte[] buf = new byte[BLOCK];
            private int n;
            private int no;
            private boolean closed;

            @Override
            public void write(int b) throws IOException {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                while (len > 0) {
                    if (n == BLOCK) {
                        block(false);
                    }
                    int k = Math.min(len, BLOCK - n);
                    System.arraycopy(b, off, buf, n, k);
                    n += k;
                    off += k;
                    len -= k;
                }
            }

            private void block(boolean last) throws IOException {
                try {
                    to.write(cipher(Cipher.ENCRYPT_MODE, key, h, no++, last).doFinal(buf, 0, n));
                } catch (GeneralSecurityException e) {
                    throw new IOException(e);
                }
                n = 0;
            }

            @Override
            public void close() throws IOException {
                if (!closed) {
                    closed = true;
                    block(true);
                    to.close();
                }
            }
        };
    }

    /** Whether the file starts like one of these. */
    public static boolean looksRight(byte[] start) {
        return start.length >= MAGIC.length && Arrays.equals(MAGIC, Arrays.copyOf(start, MAGIC.length));
    }

    /** Every block is checked before a byte of it is given out; the end of the stream is the end of the whole file. */
    public static InputStream read(InputStream from, char[] password) throws IOException {
        DataInputStream in = new DataInputStream(from);
        byte[] raw = in.readNBytes(Head.SIZE);
        if (!looksRight(raw)) {
            throw new Damaged("Đây không phải file .jcrawl.");
        }
        if (raw.length < Head.SIZE) {
            throw new Damaged("File chỉ có một phần, chép lại từ máy kia.");
        }
        ByteBuffer b = ByteBuffer.wrap(raw, MAGIC.length, Head.SIZE - MAGIC.length);
        byte[] salt = new byte[16];
        byte[] prefix = new byte[7];
        byte[] check = new byte[8];
        b.get(salt);
        int iterations = b.getInt();
        b.get(prefix).get(check);
        if (iterations < 1000 || iterations > MAX_ITERATIONS) {
            throw new Damaged("Phần đầu file bị hỏng.");
        }
        SecretKeySpec key = key(password, salt, iterations);
        if (!java.security.MessageDigest.isEqual(check, check(key))) {
            throw new WrongPassword();
        }
        Head h = new Head(raw, salt, iterations, prefix, check);
        return new InputStream() {
            private byte[] plain = new byte[0];
            private int at;
            private int no;
            private boolean ended;
            private byte[] next = in.readNBytes(BLOCK + TAG);

            private boolean more() throws IOException {
                while (at == plain.length) {
                    if (ended) {
                        return false;
                    }
                    byte[] now = next;
                    next = now.length < BLOCK + TAG ? new byte[0] : in.readNBytes(BLOCK + TAG);
                    boolean last = next.length == 0;
                    if (now.length < TAG) {
                        throw new Damaged("File chỉ có một phần, chép lại từ máy kia.");
                    }
                    try {
                        plain = cipher(Cipher.DECRYPT_MODE, key, h, no++, last).doFinal(now);
                    } catch (GeneralSecurityException e) {
                        throw new Damaged("File bị hỏng hoặc chỉ có một phần, chép lại từ máy kia.");
                    }
                    at = 0;
                    ended = last;
                }
                return true;
            }

            @Override
            public int read() throws IOException {
                return more() ? plain[at++] & 0xff : -1;
            }

            @Override
            public int read(byte[] to, int off, int len) throws IOException {
                if (len == 0) {
                    return 0;
                }
                if (!more()) {
                    return -1;
                }
                int k = Math.min(len, plain.length - at);
                System.arraycopy(plain, at, to, off, k);
                at += k;
                return k;
            }

            @Override
            public void close() throws IOException {
                from.close();
            }
        };
    }

    /** Reads to the end, so that everything was checked. */
    static void drain(InputStream in) throws IOException {
        byte[] b = new byte[64 * 1024];
        while (in.read(b) >= 0) {
            // only checked
        }
        if (in.read() != -1) {
            throw new EOFException();
        }
    }
}
