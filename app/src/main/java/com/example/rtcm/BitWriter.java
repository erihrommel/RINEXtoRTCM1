package com.example.rtcm;

import java.io.ByteArrayOutputStream;

public class BitWriter {
    private ByteArrayOutputStream outputStream;
    private int currentByte;
    private int bitCount;

    public BitWriter() {
        outputStream = new ByteArrayOutputStream();
        currentByte = 0;
        bitCount = 0;
    }

    public void writeBits(long value, int numBits) {
        if (numBits <= 0) return;

        for (int i = numBits - 1; i >= 0; i--) {
            int bit = (int) ((value >> i) & 1);
            currentByte = (currentByte << 1) | bit;
            bitCount++;

            if (bitCount == 8) {
                outputStream.write(currentByte);
                currentByte = 0;
                bitCount = 0;
            }
        }
    }

    public void writeSignedBits(long value, int numBits) {
        // Для signed чисел используем дополнение до двух
        if (value < 0) {
            long mask = (1L << numBits) - 1;
            value = mask + value + 1;
        }
        writeBits(value, numBits);
    }

    public void alignToByte() {
        if (bitCount > 0) {
            currentByte <<= (8 - bitCount);
            outputStream.write(currentByte);
            currentByte = 0;
            bitCount = 0;
        }
    }

    public byte[] toByteArray() {
        alignToByte();
        return outputStream.toByteArray();
    }

    public int getBitPosition() {
        return bitCount;
    }
}
