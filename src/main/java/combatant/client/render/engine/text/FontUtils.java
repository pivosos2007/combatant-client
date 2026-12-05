/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.text;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

import java.awt.Font;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public enum FontUtils {
    ;
    private static final String FONT_ROOT = "font";
    private static final String MSDF_ROOT = "font/msdf";

    public static InputStream streamBuiltin(String name) {
        return streamBuiltin(Identifier.fromNamespaceAndPath("combatant", FONT_ROOT + "/" + name));
    }

    public static InputStream streamBuiltin(Identifier id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || id == null) return null;
        ResourceManager rm = mc.getResourceManager();
        try {
            var res = rm.getResource(id);
            if (res.isEmpty()) return null;
            return res.get().open();
        } catch (Exception ignored) {
            return null;
        }
    }

    public static Identifier msdfResource(FontFace face, String extension) {
        if (!(face.source() instanceof FontFace.Resource resource)) return null;
        Identifier id = resource.id();
        String path = id.getPath();
        if (face.isAtlasOnly() && path.startsWith(MSDF_ROOT + "/")) {
            int dot = path.lastIndexOf('.');
            if (dot < 0) return null;
            return Identifier.fromNamespaceAndPath(id.getNamespace(), path.substring(0, dot) + "." + extension);
        }
        String prefix = FONT_ROOT + "/";
        if (!path.startsWith(prefix)) return null;
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        if (dot <= slash) return null;
        return Identifier.fromNamespaceAndPath(id.getNamespace(), MSDF_ROOT + "/" + path.substring(prefix.length(), dot) + "." + extension);
    }

    public static InputStream streamFile(File file) {
        try {
            return new FileInputStream(file);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static List<String> getSearchPaths() {
        List<String> out = new ArrayList<>();
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

        if (os.contains("win")) {
            out.add(System.getenv("WINDIR") + "\\Fonts");
        } else if (os.contains("mac")) {
            out.add("/System/Library/Fonts");
            out.add("/Library/Fonts");
            out.add(System.getProperty("user.home") + "/Library/Fonts");
        } else {
            out.add("/usr/share/fonts");
            out.add("/usr/local/share/fonts");
            out.add(System.getProperty("user.home") + "/.fonts");
            out.add(System.getProperty("user.home") + "/.local/share/fonts");
        }

        return out;
    }

    public static List<FontFace> loadSystem(File root, Map<FontFace.Source, FontFace> previous) {
        List<FontFace> faces = new ArrayList<>();
        if (root == null || !root.isDirectory()) return faces;

        try (Stream<Path> stream = Files.walk(root.toPath())) {
            stream.filter(Files::isRegularFile).filter(path -> {
                String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
                return name.endsWith(".ttf") || name.endsWith(".otf");
            }).sorted().forEach(path -> {
                try {
                    Path realPath = path.toRealPath();
                    BasicFileAttributes attributes = Files.readAttributes(realPath, BasicFileAttributes.class);
                    if (attributes.size() <= 0 || attributes.size() > 64L * 1024 * 1024) return;
                    FontFace.SystemFile source = new FontFace.SystemFile(realPath,
                            attributes.size(), attributes.lastModifiedTime().toMillis());
                    FontFace cached = previous.get(source);
                    if (cached != null) {
                        faces.add(cached);
                        return;
                    }
                    FontInfo info = readFontInfo(realPath.toFile(), false);
                    if (info != null) faces.add(new FileFontFace(info, source));
                } catch (IOException | RuntimeException ignored) {
                }
            });
        } catch (IOException | RuntimeException ignored) {
        }
        return faces;
    }

    public static byte[] readBytes(InputStream in) {
        try {
            return in.readAllBytes();
        } catch (Exception ignored) {
            return new byte[0];
        }
    }

    static FontInfo readFontInfo(File file, boolean staticOnly) {
        // AWT validates the font and supplies a fallback name; OS/2 supplies actual weight/width/style.
        try (InputStream in = new FileInputStream(file); RandomAccessFile sfnt = new RandomAccessFile(file, "r")) {
            int signature = sfnt.readInt();
            if (signature != 0x00010000 && signature != 0x4f54544f && signature != 0x74727565) return null;
            int count = sfnt.readUnsignedShort();
            if (count > 4096 || 12L + count * 16L > sfnt.length()) return null;
            sfnt.seek(12);
            long namesOffset = -1;
            long namesLength = 0;
            long os2Offset = -1;
            long os2Length = 0;
            java.util.Set<Integer> tags = new java.util.HashSet<>();
            for (int i = 0; i < count; i++) {
                int tag = sfnt.readInt();
                if (!tags.add(tag)) return null;
                sfnt.readInt();
                long offset = Integer.toUnsignedLong(sfnt.readInt());
                long length = Integer.toUnsignedLong(sfnt.readInt());
                if (offset > sfnt.length() || length > sfnt.length() - offset) return null;
                if (staticOnly && tag == 0x66766172) return null; // Variable axes are not supported by the raster contract.
                if (tag == 0x4f532f32) { os2Offset = offset; os2Length = length; }
                if (tag == 0x6e616d65) { namesOffset = offset; namesLength = length; }
            }
            if (staticOnly && (!tags.containsAll(java.util.Set.of(0x68656164, 0x68686561, 0x686d7478, 0x6d617870, 0x636d6170))
                    || !(tags.contains(0x676c7966) && tags.contains(0x6c6f6361) || tags.contains(0x43464620)))) return null;
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            String family = font.getFamily(Locale.ROOT);
            int weight = font.isBold() ? 700 : 400;
            int width = 5;
            FontInfo.Style style = font.isItalic() ? FontInfo.Style.ITALIC : FontInfo.Style.NORMAL;
            if (os2Offset >= 0 && os2Length >= 8) {
                sfnt.seek(os2Offset + 4);
                int actualWeight = sfnt.readUnsignedShort();
                int actualWidth = sfnt.readUnsignedShort();
                if (actualWeight >= 1 && actualWeight <= 1000) weight = actualWeight;
                if (actualWidth >= 1 && actualWidth <= 9) width = actualWidth;
                if (os2Length >= 64) {
                    sfnt.seek(os2Offset + 62);
                    int flags = sfnt.readUnsignedShort();
                    style = (flags & (1 << 9)) != 0 ? FontInfo.Style.OBLIQUE
                            : (flags & 1) != 0 ? FontInfo.Style.ITALIC : FontInfo.Style.NORMAL;
                }
            }
            if (namesOffset >= 0) {
                String typographicFamily = readTypographicFamily(sfnt, namesOffset, namesLength);
                if (typographicFamily != null) family = typographicFamily;
            }
            if (family == null || family.isBlank() || family.length() > 200
                    || family.codePoints().anyMatch(Character::isISOControl)) return null;
            return new FontInfo(family, weight, style, width);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String readTypographicFamily(RandomAccessFile font, long offset, long length) throws IOException {
        if (length < 6) return null;
        font.seek(offset + 2);
        int count = font.readUnsignedShort();
        int strings = font.readUnsignedShort();
        if (6L + count * 12L > length || strings > length || count > 4096) return null;
        int bestRank = Integer.MAX_VALUE;
        String best = null;
        for (int i = 0; i < count; i++) {
            font.seek(offset + 6L + i * 12L);
            int platform = font.readUnsignedShort();
            int encoding = font.readUnsignedShort();
            int language = font.readUnsignedShort();
            int name = font.readUnsignedShort();
            int size = font.readUnsignedShort();
            int start = font.readUnsignedShort();
            if ((name != 16 && name != 1) || size == 0 || size > 4096 || (size & 1) != 0) continue;
            if (platform != 0 && !(platform == 3 && (encoding == 1 || encoding == 10))) continue;
            long relative = (long) strings + start;
            if (relative > length || size > length - relative) continue;
            int rank = (name == 16 ? 0 : 10) + (platform == 3 && language == 0x0409 ? 0 : platform == 0 ? 1 : 2);
            if (rank >= bestRank) continue;
            byte[] data = new byte[size];
            font.seek(offset + relative);
            font.readFully(data);
            String candidate = new String(data, StandardCharsets.UTF_16BE).trim();
            if (candidate.isBlank() || candidate.codePoints().anyMatch(Character::isISOControl)) continue;
            bestRank = rank;
            best = candidate;
        }
        return best;
    }
}
