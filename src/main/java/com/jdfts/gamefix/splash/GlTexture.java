package com.jdfts.gamefix.splash;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;

import javax.imageio.ImageIO;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/**
 * Plain RGBA texture for the splash thread. Mirrors what Forge's own
 * SplashProgress$Texture does (ImageIO -> glTexImage2D), with nearest-neighbour
 * filtering so text rendered 1:1 stays crisp.
 */
public final class GlTexture {

    private final int id;
    private int width;
    private int height;

    private GlTexture(int id, int width, int height) {
        this.id = id;
        this.width = width;
        this.height = height;
    }

    public static GlTexture load(InputStream in) throws IOException {
        BufferedImage image = ImageIO.read(in);
        if (image == null) {
            throw new IOException("not a readable image");
        }
        return fromImage(image);
    }

    /** Uploads an ARGB image as-is (caller must have a current GL context). */
    public static GlTexture fromImage(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        IntBuffer buffer = toIntBuffer(image);

        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        return new GlTexture(id, w, h);
    }

    /** Switches between GL_LINEAR (photos/video) and GL_NEAREST (pixel-crisp text). */
    public void setSmooth(boolean smooth) {
        int mode = smooth ? GL11.GL_LINEAR : GL11.GL_NEAREST;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, mode);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, mode);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    private static IntBuffer toIntBuffer(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] pixels = new int[w * h];
        image.getRGB(0, 0, w, h, pixels, 0, w);
        IntBuffer buffer = BufferUtils.createIntBuffer(w * h);
        buffer.put(pixels).flip();
        return buffer;
    }

    /**
     * Re-uploads pixel data into this texture (video frames). Falls back to a
     * full re-allocation when the frame size changed.
     */
    public void update(BufferedImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        IntBuffer buffer = toIntBuffer(image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        if (w == width && h == height) {
            GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        } else {
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            this.width = w;
            this.height = h;
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
    }

    public void bind() {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
    }

    public void delete() {
        GL11.glDeleteTextures(id);
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public int getId() {
        return id;
    }
}
