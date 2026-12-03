package darkestfear.converter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;


public final class IpaConverter {

    private static final String[] ATLASES = {"LEVEL_GRAPHICS", "CHARACTERS", "HUD"};
    private static final String[] THEMES = {"wood", "stone", "tile"};
    private static final int SCALE = 2;
    private static final double PEAK = 0.98;

    private final Map<String, Map<String, Sprite>> atlases = new LinkedHashMap<>();

    public IpaConverter() {
    }

    public static void main(String[] args) {
        if (args.length != 2) {
            System.err.println("Usage: df-convert <DarkestFear.ipa> <pack.zip>");
            System.exit(2);
        }
        try {
            new IpaConverter().convert(new File(args[0]), new File(args[1]));
            System.out.println("Wrote " + args[1]);
        } catch (IOException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }
    }

    public void convert(File ipa, File pack) throws IOException {
        if (!ipa.isFile()) {
            throw new IOException(ipa + " doesn't exist.");
        }
        Map<String, byte[]> images = new LinkedHashMap<>();
        List<String> sounds = new ArrayList<>();
        List<String> events = new ArrayList<>();
        try (ZipFile zip = new ZipFile(ipa)) {
            String data = null;
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (e.getName().matches("Payload/[^/]+\\.app/data/" + ATLASES[0] + "\\.dat")) {
                    data = e.getName().substring(0, e.getName().lastIndexOf('/') + 1);
                }
            }
            if (data == null) {
                throw new IOException("This isn't the Darkest Fear IPA: it has no " + ATLASES[0] + ".dat.");
            }
            for (String atlas : ATLASES) {
                images.put(atlas + ".png", straightAlpha(read(zip, data + atlas + ".png"), atlas));
                atlases.put(atlas, table(read(zip, data + atlas + ".dat")));
            }
            for (String[] line : mapping().get("sounds")) {
                images.put("sounds/" + line[1], read(zip, data + "audio/" + line[1]));
                sounds.add("    \"" + line[0] + "\": { \"file\": \"sounds/" + line[1] + "\" }");
            }
            for (String[] line : mapping().get("events")) {
                List<String> files = new ArrayList<>();
                byte[][] audio = new byte[line.length][];
                double boost = Double.MAX_VALUE;
                for (int i = 2; i < line.length; i++) {
                    audio[i] = read(zip, data + "audio/" + line[i]);
                    boost = Math.min(boost, headroom(audio[i]));
                }
                String folder = boost > 1 ? "sounds/x" + Math.round(boost * 100) + "/" : "sounds/";
                for (int i = 2; i < line.length; i++) {
                    images.put(folder + line[i], boost > 1 ? amplified(audio[i], boost) : audio[i]);
                    files.add("\"" + folder + line[i] + "\"");
                }
                String volume = String.format(java.util.Locale.ROOT, "%.2f", Double.parseDouble(line[1]) / Math.max(boost, 1));
                events.add("    \"" + line[0] + "\": { \"volume\": " + volume + ", \"files\": [" + String.join(", ", files) + "] }");
            }
        } catch (java.util.zip.ZipException e) {
            throw new IOException(ipa + " can't be opened as an IPA.");
        }

        String json = manifest();
        int end = json.lastIndexOf("\n}");
        json = json.substring(0, end) + ",\n\n  \"sounds\": {\n" + String.join(",\n", sounds) + "\n  },\n\n  \"events\": {\n"
                + String.join(",\n", events) + "\n  }" + json.substring(end);
        File parent = pack.getAbsoluteFile().getParentFile();
        File part = File.createTempFile("pack", ".part", parent);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(part.toPath()))) {
            out.putNextEntry(new ZipEntry("pack.json"));
            out.write(json.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            for (Map.Entry<String, byte[]> image : images.entrySet()) {
                out.putNextEntry(new ZipEntry(image.getKey()));
                out.write(image.getValue());
                out.closeEntry();
            }
        }
        Files.move(part.toPath(), pack.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static int[] samples(byte[] wav) {
        boolean pcm = false;
        for (int at = 12; at + 8 <= wav.length; ) {
            int size = (wav[at + 4] & 255) | (wav[at + 5] & 255) << 8 | (wav[at + 6] & 255) << 16 | (wav[at + 7] & 255) << 24;
            String chunk = new String(wav, at, 4, StandardCharsets.ISO_8859_1);
            if (size < 0) {
                break;
            }
            if (chunk.equals("fmt ") && at + 24 <= wav.length) {
                pcm = wav[at + 8] == 1 && wav[at + 9] == 0 && wav[at + 22] == 16 && wav[at + 23] == 0;
            } else if (chunk.equals("data")) {
                return pcm ? new int[] {at + 8, Math.min(size, wav.length - at - 8) & ~1} : null;
            }
            at += 8 + size + (size & 1);
        }
        return null;
    }

    private static double headroom(byte[] audio) {
        int[] data = audio.length > 12 && audio[0] == 'R' && audio[8] == 'W' ? samples(audio) : null;
        int peak = 0;
        for (int i = 0; data != null && i < data[1]; i += 2) {
            peak = Math.max(peak, Math.abs((short) ((audio[data[0] + i] & 255) | audio[data[0] + i + 1] << 8)));
        }
        return peak == 0 ? 1 : Math.max(1, PEAK * Short.MAX_VALUE / peak);
    }

    private static byte[] amplified(byte[] wav, double gain) {
        byte[] out = wav.clone();
        int[] data = samples(wav);
        for (int i = 0; i < data[1]; i += 2) {
            int at = data[0] + i;
            long value = Math.round((short) ((wav[at] & 255) | wav[at + 1] << 8) * gain);
            int sample = (int) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
            out[at] = (byte) sample;
            out[at + 1] = (byte) (sample >> 8);
        }
        return out;
    }

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private static byte[] straightAlpha(byte[] png, String atlas) throws IOException {
        IOException unreadable = new IOException(atlas + ".png in the IPA can't be read as an image.");
        if (png.length < 33 || !Arrays.equals(Arrays.copyOf(png, PNG.length), PNG)) {
            throw unreadable;
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(png, PNG.length, png.length - PNG.length));
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        int width = 0, height = 0;
        while (in.available() >= 12) {
            int length = in.readInt();
            byte[] type = new byte[4], data = new byte[length];
            in.readFully(type);
            in.readFully(data);
            in.readInt();
            String name = new String(type, StandardCharsets.US_ASCII);
            if (name.equals("IHDR")) {
                DataInputStream header = new DataInputStream(new ByteArrayInputStream(data));
                width = header.readInt();
                height = header.readInt();
                if (header.readByte() != 8 || header.readByte() != 6 || header.readByte() != 0 || header.readByte() != 0
                        || header.readByte() != 0) {
                    throw unreadable;
                }
            } else if (name.equals("IDAT")) {
                packed.write(data);
            }
        }
        int row = width * 4;
        byte[] raw = new byte[height * (row + 1)];
        Inflater inflater = new Inflater();
        inflater.setInput(packed.toByteArray());
        try {
            for (int got = 0; got < raw.length; ) {
                int n = inflater.inflate(raw, got, raw.length - got);
                if (n == 0) {
                    throw unreadable;
                }
                got += n;
            }
        } catch (DataFormatException e) {
            throw unreadable;
        } finally {
            inflater.end();
        }
        byte[] pixels = new byte[height * row];
        for (int y = 0; y < height; y++) {
            int filter = raw[y * (row + 1)], from = y * (row + 1) + 1, to = y * row;
            for (int x = 0; x < row; x++) {
                int left = x >= 4 ? pixels[to + x - 4] & 255 : 0;
                int up = y > 0 ? pixels[to + x - row] & 255 : 0;
                int corner = x >= 4 && y > 0 ? pixels[to + x - row - 4] & 255 : 0;
                int predicted;
                if (filter == 0) {
                    predicted = 0;
                } else if (filter == 1) {
                    predicted = left;
                } else if (filter == 2) {
                    predicted = up;
                } else if (filter == 3) {
                    predicted = (left + up) / 2;
                } else if (filter == 4) {
                    int p = left + up - corner, a = Math.abs(p - left), b = Math.abs(p - up), c = Math.abs(p - corner);
                    predicted = a <= b && a <= c ? left : b <= c ? up : corner;
                } else {
                    throw unreadable;
                }
                pixels[to + x] = (byte) (raw[from + x] + predicted);
            }
        }
        for (int at = 0; at < pixels.length; at += 4) {
            int alpha = pixels[at + 3] & 255;
            if (alpha > 0 && alpha < 255) {
                for (int k = 0; k < 3; k++) {
                    pixels[at + k] = (byte) Math.min(255, ((pixels[at + k] & 255) * 255 + alpha / 2) / alpha);
                }
            }
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        try (DeflaterOutputStream deflate = new DeflaterOutputStream(body)) {
            for (int y = 0; y < height; y++) {
                deflate.write(0);
                deflate.write(pixels, y * row, row);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(PNG);
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        DataOutputStream fields = new DataOutputStream(header);
        fields.writeInt(width);
        fields.writeInt(height);
        fields.write(new byte[] {8, 6, 0, 0, 0});
        chunk(out, "IHDR", header.toByteArray());
        chunk(out, "IDAT", body.toByteArray());
        chunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        DataOutputStream stream = new DataOutputStream(out);
        stream.writeInt(data.length);
        stream.write(name);
        stream.write(data);
        stream.writeInt((int) crc.getValue());
    }

    public static boolean isIpa(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            if (zip.getEntry("pack.json") != null) {
                return false;
            }
            for (ZipEntry e : Collections.list(zip.entries())) {
                if (e.getName().startsWith("Payload/")) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    private static byte[] read(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            throw new IOException("This isn't the Darkest Fear IPA: it has no " + name.substring(name.lastIndexOf('/') + 1) + ".");
        }
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n = in.read(buffer); n != -1; n = in.read(buffer)) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    private record Sprite(String file, int x, int y, int w, int h, int ax, int ay) {

        String json(boolean centred, String[] line, int cuesFrom) throws IOException {
            String anchor = (centred ? w / 2 : ax) + ", " + (centred ? h / 2 : ay);
            List<String> cues = new ArrayList<>();
            for (int i = cuesFrom; line != null && i < line.length; i++) {
                String[] note = line[i].split(":");
                if (note.length == 2 && note[0].equals("anchor") && note[1].matches("-?\\d+,-?\\d+")) {
                    anchor = note[1].replace(",", ", ");
                } else if (note.length == 2 && note[1].matches("\\d+,\\d+,\\d+,\\d+")) {
                    cues.add("{ \"type\": \"" + note[0] + "\", \"rect\": [" + note[1].replace(",", ", ") + "] }");
                } else {
                    throw new IOException("The mapping for sprite " + line[0] + " has a bad note: " + line[i]);
                }
            }
            StringBuilder json = new StringBuilder("{ \"file\": \"" + file + "\", \"rect\": [" + x + ", " + y + ", " + w + ", " + h
                    + "], \"anchor\": [" + anchor + "]");
            if (!cues.isEmpty()) {
                json.append(", \"cues\": [").append(String.join(", ", cues)).append("]");
            }
            return json.append(" }").toString();
        }
    }

    private static Map<String, Sprite> table(byte[] dat) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(dat));
        String file = name(in);
        int count = in.readUnsignedShort();
        Map<String, Sprite> sprites = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            String name = name(in);
            sprites.put(name, new Sprite(file, in.readUnsignedShort(), in.readUnsignedShort(), in.readUnsignedShort(),
                    in.readUnsignedShort(), in.readShort(), in.readShort()));
        }
        return sprites;
    }

    private static String name(DataInputStream in) throws IOException {
        byte[] bytes = new byte[in.readUnsignedShort()];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.ISO_8859_1);
    }

    private Sprite sprite(String name, String neededFor) throws IOException {
        int colon = name.indexOf(':');
        Sprite found = null;
        for (Map.Entry<String, Map<String, Sprite>> atlas : atlases.entrySet()) {
            if (colon >= 0 && !atlas.getKey().equals(name.substring(0, colon))) {
                continue;
            }
            Sprite sprite = atlas.getValue().get(name.substring(colon + 1));
            if (sprite == null) {
                continue;
            }
            if (found != null) {
                throw new IOException("Sprite " + name + ", needed for " + neededFor + ", is in more than one atlas.");
            }
            found = sprite;
        }
        if (found == null) {
            throw new IOException("The IPA has no sprite named " + name + ", needed for " + neededFor + ".");
        }
        return found;
    }

    private String manifest() throws IOException {
        Map<String, List<String[]>> mapping = mapping();
        StringBuilder json = new StringBuilder("{\n  \"format\": 1,\n  \"id\": \"darkest-fear-iphone\",\n  \"name\": \"Darkest Fear iPhone art\",\n  \"scale\": "
                + SCALE + ",\n\n  \"sprites\": {\n");
        Map<String, String[]> themed = new LinkedHashMap<>();
        List<String> entries = new ArrayList<>();
        for (String[] line : mapping.get("sprites")) {
            int at = line[0].indexOf('@');
            String id = at < 0 ? line[0] : line[0].substring(0, at);
            String what = "sprite " + id;
            if (at < 0 && !line[1].contains("*")) {
                entries.add("    \"" + id + "\": " + sprite(line[1], what).json(false, line, 2));
                continue;
            }
            String[] versions = themed.computeIfAbsent(id, k -> new String[THEMES.length]);
            for (int i = 0; i < THEMES.length; i++) {
                if (at < 0) {
                    versions[i] = sprite(line[1].replace("*", THEMES[i].toUpperCase()), what).json(false, line, 2);
                } else if (THEMES[i].equals(line[0].substring(at + 1))) {
                    versions[i] = sprite(line[1], what).json(false, line, 2);
                }
            }
        }
        for (Map.Entry<String, String[]> entry : themed.entrySet()) {
            List<String> versions = new ArrayList<>();
            for (int i = 0; i < THEMES.length; i++) {
                if (entry.getValue()[i] == null) {
                    throw new IOException("The mapping for sprite " + entry.getKey() + " has no " + THEMES[i] + " version.");
                }
                versions.add("      \"" + THEMES[i] + "\": " + entry.getValue()[i]);
            }
            entries.add("    \"" + entry.getKey() + "\": { \"theme\": {\n" + String.join(",\n", versions) + " } }");
        }
        json.append(String.join(",\n", entries)).append("\n  },\n\n  \"floors\": {\n");

        entries.clear();
        for (String[] line : mapping.get("floors")) {
            List<String> tiles = new ArrayList<>();
            for (int i = 1; i < line.length; i++) {
                tiles.add("      " + sprite(line[i], "the " + line[0] + " floor").json(true, null, 0));
            }
            entries.add("    \"" + line[0] + "\": [\n" + String.join(",\n", tiles) + " ]");
        }
        json.append(String.join(",\n", entries)).append("\n  },\n\n  \"shades\": {\n");

        entries.clear();
        for (String[] line : mapping.get("shades")) {
            List<String> steps = new ArrayList<>();
            for (int i = 1; i < line.length; i++) {
                steps.add("      " + sprite(line[i], "the " + line[0] + " floor shading").json(false, null, 0));
            }
            entries.add("    \"" + line[0] + "\": [\n" + String.join(",\n", steps) + " ]");
        }
        json.append(String.join(",\n", entries)).append("\n  },\n\n  \"hud\": {\n");

        entries.clear();
        for (String[] line : mapping.get("hud")) {
            entries.add("    \"" + line[0] + "\": " + sprite(line[1], "the HUD (" + line[0] + ")").json(false, null, 0));
        }
        return json.append(String.join(",\n", entries)).append("\n  }\n}\n").toString();
    }

    private static Map<String, List<String[]>> mapping() throws IOException {
        Map<String, List<String[]>> sections = new LinkedHashMap<>();
        List<String[]> section = null;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                IpaConverter.class.getResourceAsStream("/mapping.txt"), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                line = line.trim();
                if (line.startsWith("[")) {
                    section = new ArrayList<>();
                    sections.put(line.substring(1, line.length() - 1), section);
                } else if (!line.isEmpty()) {
                    section.add(line.split("\\s+"));
                }
            }
        }
        return sections;
    }
}
