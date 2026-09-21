package com.harithkeshan.procamera;

import android.graphics.Bitmap;
import android.util.Log;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * High-performance Adobe .cube 3D LUT parser and applicator.
 * Formats 3D LUT tables into 2D strip ByteBuffers for OpenGL ES fragment shader
 * trilinear sampling, and provides CPU trilinear interpolation for photo capture.
 */
public class LutCubeParser {

    private static final String TAG = "LutCubeParser";

    public static class LutData {
        public final int size;
        public final String title;
        public final ByteBuffer stripBuffer; // 2D strip texture: width = size*size, height = size, RGB8
        public final float[] rawGrid;       // Flat array: [b][g][r][3] floats for CPU photo grading

        public LutData(int size, String title, ByteBuffer stripBuffer, float[] rawGrid) {
            this.size = size;
            this.title = title;
            this.stripBuffer = stripBuffer;
            this.rawGrid = rawGrid;
        }

        public int getStripWidth() {
            return size * size;
        }

        public int getStripHeight() {
            return size;
        }
    }

    /**
     * Parses an Adobe .cube 3D LUT file from an InputStream.
     */
    public static LutData parse(InputStream inputStream, String defaultTitle) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream), 32768);
        String line;
        int size = 0;
        String title = defaultTitle;

        int totalPoints = 0;
        int stripWidth = 0;
        byte[] stripArray = null;
        float[] rawGrid = null;
        int pointIndex = 0;

        while ((line = reader.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;

            char firstChar = line.charAt(0);

            // Handle metadata / keyword lines (e.g. TITLE, LUT_3D_SIZE, DOMAIN_MIN, DOMAIN_MAX)
            if (Character.isLetter(firstChar)) {
                String upper = line.toUpperCase(Locale.US);
                if (upper.startsWith("TITLE")) {
                    int firstQuote = line.indexOf('"');
                    int lastQuote = line.lastIndexOf('"');
                    if (firstQuote != -1 && lastQuote > firstQuote) {
                        title = line.substring(firstQuote + 1, lastQuote);
                    } else {
                        String[] parts = line.split("\\s+", 2);
                        if (parts.length > 1) title = parts[1];
                    }
                } else if (upper.startsWith("LUT_3D_SIZE")) {
                    String[] parts = line.split("\\s+");
                    if (parts.length >= 2) {
                        try {
                            size = Integer.parseInt(parts[1]);
                        } catch (NumberFormatException ignored) {}
                    }
                }
                // Skip other keyword lines like DOMAIN_MIN, DOMAIN_MAX, etc.
                continue;
            }

            // Must have a valid size before parsing data lines
            if (size <= 1) continue;

            // Lazily allocate buffers once size is known and first data line is reached
            if (stripArray == null) {
                totalPoints = size * size * size;
                stripWidth = size * size;
                int stripHeight = size;
                int bufferBytes = stripWidth * stripHeight * 3;
                stripArray = new byte[bufferBytes];
                rawGrid = new float[totalPoints * 3];
            }

            if (pointIndex >= totalPoints) break;

            // Fast whitespace tokenizer for float triplets
            int len = line.length();
            int p1 = 0;
            while (p1 < len && Character.isWhitespace(line.charAt(p1))) p1++;
            int p2 = p1;
            while (p2 < len && !Character.isWhitespace(line.charAt(p2))) p2++;

            int p3 = p2;
            while (p3 < len && Character.isWhitespace(line.charAt(p3))) p3++;
            int p4 = p3;
            while (p4 < len && !Character.isWhitespace(line.charAt(p4))) p4++;

            int p5 = p4;
            while (p5 < len && Character.isWhitespace(line.charAt(p5))) p5++;
            int p6 = p5;
            while (p6 < len && !Character.isWhitespace(line.charAt(p6))) p6++;

            if (p1 >= p2 || p3 >= p4 || p5 >= p6) continue;

            float r, g, b;
            try {
                r = Float.parseFloat(line.substring(p1, p2));
                g = Float.parseFloat(line.substring(p3, p4));
                b = Float.parseFloat(line.substring(p5, p6));
            } catch (NumberFormatException e) {
                continue;
            }

            // Save raw float for CPU interpolation
            int rawIdx = pointIndex * 3;
            rawGrid[rawIdx] = r;
            rawGrid[rawIdx + 1] = g;
            rawGrid[rawIdx + 2] = b;

            // In 2D Strip Texture:
            // Slices are along X (horizontal strip of 'size' slices each of width 'size')
            // Row Y = gIdx
            // Column X = (bIdx * size) + rIdx
            int rIdx = pointIndex % size;
            int gIdx = (pointIndex / size) % size;
            int bIdx = pointIndex / (size * size);

            int stripX = (bIdx * size) + rIdx;
            int stripY = gIdx;
            int byteOffset = (stripY * stripWidth + stripX) * 3;

            byte rByte = (byte) Math.max(0, Math.min(255, Math.round(r * 255.0f)));
            byte gByte = (byte) Math.max(0, Math.min(255, Math.round(g * 255.0f)));
            byte bByte = (byte) Math.max(0, Math.min(255, Math.round(b * 255.0f)));

            stripArray[byteOffset] = rByte;
            stripArray[byteOffset + 1] = gByte;
            stripArray[byteOffset + 2] = bByte;

            pointIndex++;
        }

        if (size <= 1 || stripArray == null || pointIndex == 0) {
            throw new IOException("Failed to parse valid 3D LUT data points (size=" + size + ", points=" + pointIndex + ")");
        }

        ByteBuffer stripBuffer = ByteBuffer.allocateDirect(stripArray.length);
        stripBuffer.order(ByteOrder.nativeOrder());
        stripBuffer.put(stripArray);
        stripBuffer.position(0);

        Log.d(TAG, "Successfully parsed 3D LUT: " + title + " (Size: " + size + "^3, Points: " + pointIndex + ")");
        return new LutData(size, title, stripBuffer, rawGrid);
    }

    /**
     * Applies the 3D LUT to a Bitmap using CPU trilinear interpolation.
     * Used to bake the 3D LUT look into captured JPEG photos.
     */
    public static void applyToBitmap(Bitmap bitmap, LutData lutData, float intensity) {
        if (bitmap == null || lutData == null || intensity <= 0.001f) return;

        float clampedIntensity = Math.max(0.0f, Math.min(1.0f, intensity));
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        int size = lutData.size;
        float maxIdx = size - 1.0f;
        float[] grid = lutData.rawGrid;

        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int a = (p >> 24) & 0xFF;
            float rNorm = ((p >> 16) & 0xFF) / 255.0f;
            float gNorm = ((p >> 8) & 0xFF) / 255.0f;
            float bNorm = (p & 0xFF) / 255.0f;

            // 3D coordinates in LUT grid
            float rCoord = rNorm * maxIdx;
            float gCoord = gNorm * maxIdx;
            float bCoord = bNorm * maxIdx;

            int r0 = (int) rCoord;
            int g0 = (int) gCoord;
            int b0 = (int) bCoord;

            int r1 = Math.min(r0 + 1, size - 1);
            int g1 = Math.min(g0 + 1, size - 1);
            int b1 = Math.min(b0 + 1, size - 1);

            float dr = rCoord - r0;
            float dg = gCoord - g0;
            float db = bCoord - b0;

            // Sample 8 corners of the 3D cube
            float[] c000 = sampleGrid(grid, size, r0, g0, b0);
            float[] c100 = sampleGrid(grid, size, r1, g0, b0);
            float[] c010 = sampleGrid(grid, size, r0, g1, b0);
            float[] c110 = sampleGrid(grid, size, r1, g1, b0);
            float[] c001 = sampleGrid(grid, size, r0, g0, b1);
            float[] c101 = sampleGrid(grid, size, r1, g0, b1);
            float[] c011 = sampleGrid(grid, size, r0, g1, b1);
            float[] c111 = sampleGrid(grid, size, r1, g1, b1);

            // Trilinear interpolation for R, G, B
            float outR = trilinear(c000[0], c100[0], c010[0], c110[0], c001[0], c101[0], c011[0], c111[0], dr, dg, db);
            float outG = trilinear(c000[1], c100[1], c010[1], c110[1], c001[1], c101[1], c011[1], c111[1], dr, dg, db);
            float outB = trilinear(c000[2], c100[2], c010[2], c110[2], c001[2], c101[2], c011[2], c111[2], dr, dg, db);

            // Mix with original pixel based on intensity
            float finalR = rNorm + (outR - rNorm) * clampedIntensity;
            float finalG = gNorm + (outG - gNorm) * clampedIntensity;
            float finalB = bNorm + (outB - bNorm) * clampedIntensity;

            int intR = Math.max(0, Math.min(255, Math.round(finalR * 255.0f)));
            int intG = Math.max(0, Math.min(255, Math.round(finalG * 255.0f)));
            int intB = Math.max(0, Math.min(255, Math.round(finalB * 255.0f)));

            pixels[i] = (a << 24) | (intR << 16) | (intG << 8) | intB;
        }

        bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
    }

    private static float[] sampleGrid(float[] grid, int size, int r, int g, int b) {
        int idx = (b * size * size + g * size + r) * 3;
        return new float[]{grid[idx], grid[idx + 1], grid[idx + 2]};
    }

    private static float trilinear(float c000, float c100, float c010, float c110,
                                  float c001, float c101, float c011, float c111,
                                  float dr, float dg, float db) {
        float c00 = c000 + (c100 - c000) * dr;
        float c10 = c010 + (c110 - c010) * dr;
        float c01 = c001 + (c101 - c001) * dr;
        float c11 = c011 + (c111 - c011) * dr;

        float c0 = c00 + (c10 - c00) * dg;
        float c1 = c01 + (c11 - c01) * dg;

        return c0 + (c1 - c0) * db;
    }
}
