package com.loothud;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Iterator;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import net.runelite.client.util.Filepath;

final class LootImages
{
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private LootImages() {}

    static BufferedImage read(Filepath file, boolean background) throws IOException
    {
        if (!file.isFile() || file.size() > MAX_BYTES)
            throw new IOException("Invalid image file size");
        byte[] bytes;
        try (var input = file.openInputStream())
        {
            bytes = input.readNBytes(MAX_BYTES + 1);
        }
        if (bytes.length > MAX_BYTES) throw new IOException("Image too large");
        try (var stream = new MemoryCacheImageInputStream(new java.io.ByteArrayInputStream(bytes)))
        {
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("PNG");
            if (!readers.hasNext()) throw new IOException("PNG reader unavailable");
            ImageReader reader = readers.next();
            try
            {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > (background ? 2048 : 512) || height > 512)
                    throw new IOException("Image dimensions exceed limit");
                return reader.read(0);
            }
            finally
            {
                reader.dispose();
            }
        }
    }

    static String importImage(Filepath source, Filepath directory, boolean background) throws IOException
    {
        BufferedImage image = read(source, background);
        directory.createDirectories();
        String name = UUID.randomUUID() + ".png";
        Filepath destination = directory.joinSegment(name);
        try
        {
            try (var output = destination.openOutputStream();
                 var stream = new MemoryCacheImageOutputStream(output))
            {
                if (!ImageIO.write(image, "PNG", stream)) throw new IOException("PNG writer unavailable");
            }
            if (destination.size() > MAX_BYTES) throw new IOException("Encoded image too large");
            return name;
        }
        catch (IOException | RuntimeException e)
        {
            destination.deleteIfExists();
            throw e;
        }
    }
}
