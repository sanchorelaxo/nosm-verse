package com.nosm.elearning.ariadne.scene;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Keeps named objects alive across a scene swap.
 *
 * <p>A displacement load ({@code load oar}, no {@code --merge}) deletes every
 * object in the region before it reads the archive, so anything the region must
 * keep - the Ariadne controller prim among it - is destroyed by the swap. The
 * fix is to snapshot the region first, cut that snapshot down to the objects
 * whose name matches the preserve list, let the swap do its work, and merge the
 * preserve archive back afterwards.
 *
 * <p>The filter works on raw tar blocks inside the gzipped OAR, so it needs no
 * archive library: headers are copied verbatim and data blocks padded to 512
 * bytes, which is all OpenSim's loader reads.
 */
class ScenePreserver {

    /** The filtered preserve archive plus the full snapshot it came from. */
    record Capture(Path preserve, Path snapshot) {
    }

    /** Object names that must survive a swap unless configured otherwise. */
    static final List<String> DEFAULT_PREFIXES = List.of("Ariadne");

    private static final int BLOCK = 512;
    private static final int NAME_OFFSET = 0;
    private static final int NAME_LENGTH = 100;
    private static final int SIZE_OFFSET = 124;
    private static final int SIZE_LENGTH = 12;
    private static final int CHECKSUM_OFFSET = 148;
    private static final int CHECKSUM_LENGTH = 8;
    private static final int FLAG_OFFSET = 156;
    private static final int MAGIC_OFFSET = 257;
    private static final int PREFIX_OFFSET = 345;
    private static final int PREFIX_LENGTH = 155;

    private final List<String> prefixes;
    private final long snapshotTimeoutMillis;

    ScenePreserver() {
        this(DEFAULT_PREFIXES, 120_000L);
    }

    ScenePreserver(List<String> prefixes) {
        this(prefixes, 120_000L);
    }

    ScenePreserver(List<String> prefixes, long snapshotTimeoutMillis) {
        this.prefixes = List.copyOf(prefixes);
        this.snapshotTimeoutMillis = snapshotTimeoutMillis;
    }

    /**
     * Snapshots the region and returns a temporary archive holding only the
     * preserved objects, or {@code null} when nothing matched.
     */
    Capture capture(OpenSimConsole console, Path dir) {
        Path snapshot = dir.resolve(".region-snapshot-" + UUID.randomUUID() + ".tgz");
        Path preserve = dir.resolve(".preserve-" + UUID.randomUUID() + ".tgz");
        try {
            console.command("save oar \"" + snapshot.toAbsolutePath() + "\"");
            awaitCompleteSnapshot(snapshot);
            int kept = filter(snapshot, preserve);
            if (kept == 0) {
                Files.deleteIfExists(preserve);
                Files.deleteIfExists(snapshot);
                return null;
            }
            return new Capture(preserve, snapshot);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to build the preserve archive", e);
        }
    }

    /**
     * The console returns from {@code save oar} before OpenSim has finished
     * writing, so the file is polled until its size is stable and the gzip
     * stream reads cleanly. A snapshot that never completes is an error, not a
     * reason to carry on: a displacement load without a preserve archive would
     * delete the very objects it is meant to keep.
     */
    private void awaitCompleteSnapshot(Path snapshot) {
        long deadline = System.currentTimeMillis() + snapshotTimeoutMillis;
        long lastSize = -1;
        while (System.currentTimeMillis() < deadline) {
            long size = 0;
            try {
                if (Files.exists(snapshot)) {
                    size = Files.size(snapshot);
                }
            } catch (IOException e) {
                size = -1;
            }
            if (size > 0 && size == lastSize && readsCompletely(snapshot)) {
                return;
            }
            lastSize = size;
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for " + snapshot, e);
            }
        }
        throw new IllegalStateException("save oar did not finish within "
                + snapshotTimeoutMillis + " ms: " + snapshot);
    }

    /** Reads the whole gzip stream so a truncated or still-growing file is rejected. */
    private static boolean readsCompletely(Path archive) {
        try (InputStream in = new GZIPInputStream(
                new BufferedInputStream(Files.newInputStream(archive)))) {
            byte[] buffer = new byte[8192];
            while (in.read(buffer) >= 0) {
                // draining validates the gzip trailer
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Copies only the preserved entries; returns the number of objects kept. */
    int filter(Path archive, Path out) throws IOException {
        int keptObjects = 0;
        try (InputStream in = new GZIPInputStream(
                     new BufferedInputStream(Files.newInputStream(archive)));
             OutputStream os = new GZIPOutputStream(
                     new BufferedOutputStream(Files.newOutputStream(out)))) {
            byte[] header = new byte[BLOCK];
            byte[] data = new byte[BLOCK];
            while (true) {
                if (!readBlock(in, header)) {
                    break;
                }
                if (isZero(header)) {
                    break;
                }
                String name = entryName(header);
                char flag = flag(header);
                boolean meta = flag == 'x' || flag == 'g' || flag == 'L' || flag == 'K';
                boolean keep = meta || keepEntry(name);
                if (keep) {
                    writeBlock(os, header);
                }
                long remaining = entrySize(header);
                while (remaining > 0) {
                    if (!readBlock(in, data)) {
                        throw new IOException("Truncated tar entry: " + name);
                    }
                    if (keep) {
                        writeBlock(os, data);
                    }
                    remaining -= BLOCK;
                }
                if (keep && !meta && name.startsWith("objects/") && name.endsWith(".xml")) {
                    keptObjects++;
                }
            }
            writeBlock(os, new byte[BLOCK]);
            writeBlock(os, new byte[BLOCK]);
        }
        return keptObjects;
    }

    /** True when the entry survives: archive manifest, assets, settings, preserved objects. */
    boolean keepEntry(String name) {
        if (name.equals("archive.xml") || name.startsWith("assets/")
                || name.startsWith("settings/")) {
            return true;
        }
        return isPreservedObject(name);
    }

    /** True for an object entry whose name starts with one of the preserve prefixes. */
    boolean isPreservedObject(String name) {
        if (!name.startsWith("objects/") || !name.endsWith(".xml")) {
            return false;
        }
        String objectName = objectName(name);
        return prefixes.stream().anyMatch(objectName::startsWith);
    }

    /**
     * True when the archive brings its own preserved objects. Merging ours back
     * on top would duplicate them (two controllers listening to every chat
     * command), so such a swap is a plain replacement.
     */
    boolean archiveHasPreserved(Path archive) {
        try (InputStream in = new GZIPInputStream(
                new BufferedInputStream(Files.newInputStream(archive)))) {
            byte[] header = new byte[BLOCK];
            byte[] data = new byte[BLOCK];
            while (readBlock(in, header)) {
                if (isZero(header)) {
                    return false;
                }
                String name = entryName(header);
                if (isPreservedObject(name)) {
                    return true;
                }
                long remaining = entrySize(header);
                while (remaining > 0) {
                    if (!readBlock(in, data)) {
                        return false;
                    }
                    remaining -= BLOCK;
                }
            }
            return false;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to inspect " + archive, e);
        }
    }

    /** {@code objects/Ariadne Controller_088-121--002__<uuid>.xml} -> {@code Ariadne Controller}. */
    static String objectName(String entryName) {
        String base = entryName.substring(entryName.lastIndexOf('/') + 1);
        if (base.endsWith(".xml")) {
            base = base.substring(0, base.length() - 4);
        }
        int uuidSplit = base.lastIndexOf("__");
        if (uuidSplit > 0) {
            base = base.substring(0, uuidSplit);
        }
        int locationSplit = base.lastIndexOf('_');
        if (locationSplit > 0) {
            base = base.substring(0, locationSplit);
        }
        return base;
    }

    private static boolean readBlock(InputStream in, byte[] block) throws IOException {
        int read = 0;
        while (read < block.length) {
            int n = in.read(block, read, block.length - read);
            if (n < 0) {
                if (read == 0) {
                    return false;
                }
                Arrays.fill(block, read, block.length, (byte) 0);
                return true;
            }
            read += n;
        }
        return true;
    }

    private static void writeBlock(OutputStream os, byte[] block) throws IOException {
        os.write(block);
    }

    private static boolean isZero(byte[] block) {
        for (byte b : block) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static String entryName(byte[] header) {
        String name = text(header, NAME_OFFSET, NAME_LENGTH);
        String prefix = text(header, PREFIX_OFFSET, PREFIX_LENGTH);
        return prefix.isEmpty() ? name : prefix + "/" + name;
    }

    private static String text(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) {
            end++;
        }
        return new String(header, offset, end - offset, StandardCharsets.UTF_8).trim();
    }

    private static char flag(byte[] header) {
        byte b = header[FLAG_OFFSET];
        return b == 0 ? '0' : (char) b;
    }

    private static long entrySize(byte[] header) {
        String octal = text(header, SIZE_OFFSET, SIZE_LENGTH);
        if (octal.isEmpty()) {
            return 0;
        }
        try {
            return Long.parseLong(octal, 8);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}