/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Lossless JPEG metadata removal: drops EXIF, XMP, IPTC, comments and everything after the end
 * of the image. The compressed image data and the colour profile are left untouched.
 */
public final class JpegMetadataStripper {
    private JpegMetadataStripper() { }

    private static int read(InputStream in) throws IOException {
        int b = in.read();
        if( b < 0 )
            throw new EOFException("truncated JPEG");
        return b;
    }

    private static byte[] readFully(InputStream in, int n) throws IOException {
        byte[] b = new byte[n];
        int off = 0;
        while( off < n ) {
            int r = in.read(b, off, n-off);
            if( r < 0 )
                throw new EOFException("truncated JPEG");
            off += r;
        }
        return b;
    }

    private static boolean startsWith(byte[] data, String prefix) {
        if( data.length < prefix.length() )
            return false;
        for(int i=0;i<prefix.length();i++) {
            if( data[i] != (byte)prefix.charAt(i) )
                return false;
        }
        return true;
    }

    private static boolean keep(int marker, byte[] payload) {
        if( marker == 0xFE )
            return false; // comment
        if( marker >= 0xE0 && marker <= 0xEF ) {
            if( marker == 0xE0 )
                return startsWith(payload, "JFIF"); // not JFXX, which can hold a thumbnail
            if( marker == 0xE2 )
                return startsWith(payload, "ICC_PROFILE");
            if( marker == 0xEE )
                return startsWith(payload, "Adobe"); // needed for correct colour decoding
            return false;
        }
        return true;
    }

    public static void strip(InputStream in, OutputStream out) throws IOException {
        if( read(in) != 0xFF || read(in) != 0xD8 )
            throw new IOException("not a JPEG");
        out.write(0xFF);
        out.write(0xD8);
        while( true ) {
            int b = read(in);
            if( b != 0xFF )
                throw new IOException("marker expected");
            int marker = read(in);
            while( marker == 0xFF ) // fill bytes
                marker = read(in);
            if( marker == 0xD9 ) {
                out.write(0xFF);
                out.write(0xD9);
                return;
            }
            int len = (read(in)<<8) | read(in);
            if( len < 2 )
                throw new IOException("invalid segment length");
            byte[] payload = readFully(in, len-2);
            if( keep(marker, payload) ) {
                out.write(0xFF);
                out.write(marker);
                out.write(len>>8);
                out.write(len&255);
                out.write(payload);
            }
            if( marker == 0xDA ) {
                if( copyEntropyData(in, out) )
                    return;
            }
        }
    }

    /** Copies scan data. Returns true when the end of image was reached, otherwise false when a
     *  further marker (progressive JPEG) was consumed and written. */
    private static boolean copyEntropyData(InputStream in, OutputStream out) throws IOException {
        int prev = read(in);
        while( true ) {
            int cur = read(in);
            if( prev == 0xFF && cur == 0xD9 ) {
                out.write(0xFF);
                out.write(0xD9);
                return true;
            }
            if( prev == 0xFF && cur != 0x00 && cur != 0xFF && !(cur >= 0xD0 && cur <= 0xD7) ) {
                // new segment (DHT or SOS between progressive scans): always image data
                int len = (read(in)<<8) | read(in);
                if( len < 2 )
                    throw new IOException("invalid segment length");
                byte[] payload = readFully(in, len-2);
                out.write(0xFF);
                out.write(cur);
                out.write(len>>8);
                out.write(len&255);
                out.write(payload);
                prev = read(in);
                continue;
            }
            out.write(prev);
            prev = cur;
        }
    }

    public static byte[] strip(byte[] jpeg) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(jpeg.length);
        strip(new java.io.ByteArrayInputStream(jpeg), o);
        return o.toByteArray();
    }
}
