// SPDX-License-Identifier: GPL-3.0-only
import com.android.tools.smali.baksmali.Baksmali;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.ClassDef;
import com.android.tools.smali.dexlib2.iface.DexFile;
import com.android.tools.smali.dexlib2.writer.io.FileDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import com.android.tools.smali.smali.Smali;
import com.android.tools.smali.smali.SmaliOptions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

/** Work on the launcher's original DEX partitions in a fresh build directory. */
public final class Dex {
    private static final int API = 34;
    private static final Opcodes OPCODES = Opcodes.forApi(API);

    private static DexFile read(Path path) throws IOException {
        return DexFileFactory.loadDexFile(path.toFile(), OPCODES);
    }

    private static void unpack(String name) throws IOException {
        var options = new BaksmaliOptions();
        options.apiLevel = API;
        var directory = Path.of("sm", name.substring(0, name.length() - 4));
        Files.createDirectory(directory);
        int jobs = Math.min(6, Runtime.getRuntime().availableProcessors());
        if (!Baksmali.disassembleDexFile(read(Path.of("dex", name)), directory.toFile(), jobs, options)) {
            throw new IOException("Failed to disassemble " + name);
        }
    }

    private static Map<String, ClassDef> assemble() throws IOException {
        var options = new SmaliOptions();
        options.apiLevel = API;
        options.jobs = 1;
        options.outputDexFile = "changes.dex";
        if (!Smali.assemble(options, "changed")) {
            throw new IOException("Failed to assemble the patched classes");
        }
        Map<String, ClassDef> replacements = new HashMap<>();
        for (ClassDef cls : read(Path.of(options.outputDexFile)).getClasses()) {
            replacements.put(cls.getType(), cls);
        }
        return replacements;
    }

    private static void merge(String name, Map<String, ClassDef> replacements) throws IOException {
        var pool = new DexPool(OPCODES);
        int before = replacements.size();
        for (ClassDef original : read(Path.of("dex", name)).getClasses()) {
            ClassDef patched = replacements.remove(original.getType());
            pool.internClass(patched == null ? original : patched);
        }
        if (replacements.size() == before) {
            throw new IOException("No patched classes for " + name);
        }
        var output = new FileDataStore(Path.of("out", name).toFile());
        try {
            pool.writeTo(output);
        } finally {
            output.close();
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || !(args[0].equals("unpack") || args[0].equals("merge"))) {
            throw new IllegalArgumentException("Usage: Dex unpack|merge classes.dex [classes2.dex ...]");
        }
        var seen = new HashSet<String>();
        for (int i = 1; i < args.length; i++) {
            if (!args[i].matches("classes[2-5]?\\.dex") || !seen.add(args[i])) {
                throw new IllegalArgumentException("Unexpected or repeated DEX name: " + args[i]);
            }
        }
        boolean merging = args[0].equals("merge");
        var replacements = merging ? assemble() : Map.<String, ClassDef>of();
        for (int i = 1; i < args.length; i++) {
            if (merging) {
                merge(args[i], replacements);
            } else {
                unpack(args[i]);
            }
        }
        if (!replacements.isEmpty()) {
            throw new IOException("Classes absent from the selected DEX files: " + replacements.keySet());
        }
    }
}
