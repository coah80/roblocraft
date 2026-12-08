package com.roblocraft.luau.dev;

import com.roblocraft.luau.ast.AstNameTable;
import com.roblocraft.luau.ast.Location;
import com.roblocraft.luau.ast.ParseError;
import com.roblocraft.luau.ast.ParseErrors;
import com.roblocraft.luau.ast.ParseOptions;
import com.roblocraft.luau.ast.ParseResult;
import com.roblocraft.luau.ast.Parser;
import com.roblocraft.luau.bytecode.BytecodeBuilder;
import com.roblocraft.luau.compiler.CompileError;
import com.roblocraft.luau.compiler.CompileOptions;
import com.roblocraft.luau.compiler.Compiler;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public final class LuauCompileCli {
    private LuauCompileCli() {}

    static final String NL = File.separatorChar == '\\' ? "\r\n" : "\n";

    enum CompileFormat {
        Text,
        Binary,
        Remarks,
        Codegen,
        CodegenAsm,
        CodegenIr,
        CodegenVerbose,
        CodegenNull,
        Null
    }

    static final class GlobalOptions {
        int optimizationLevel = 1;
        int debugLevel = 1;
        int typeInfoLevel = 0;
        String vectorLib = null;
        String vectorCtor = null;
        String vectorType = null;
        boolean onlyParse = false;
        boolean parseCst = false;
    }

    static final class CompileStats {
        long lines;
        long bytecode;
        double readTime;
        double parseTime;
        double compileTime;
    }

    static CompileOptions copts(GlobalOptions globalOptions) {
        CompileOptions result = new CompileOptions();
        result.optimizationLevel = globalOptions.optimizationLevel;
        result.debugLevel = globalOptions.debugLevel;
        result.typeInfoLevel = globalOptions.typeInfoLevel;
        result.vectorLib = globalOptions.vectorLib;
        result.vectorCtor = globalOptions.vectorCtor;
        result.vectorType = globalOptions.vectorType;
        return result;
    }

    static CompileFormat getCompileFormat(String name) {
        return switch (name) {
            case "text" -> CompileFormat.Text;
            case "binary" -> CompileFormat.Binary;
            case "remarks" -> CompileFormat.Remarks;
            case "codegen" -> CompileFormat.Codegen;
            case "codegenasm" -> CompileFormat.CodegenAsm;
            case "codegenir" -> CompileFormat.CodegenIr;
            case "codegenverbose" -> CompileFormat.CodegenVerbose;
            case "codegennull" -> CompileFormat.CodegenNull;
            case "null" -> CompileFormat.Null;
            default -> null;
        };
    }

    static void report(PrintStream err, String name, Location location, String type, String message) {
        err.print(text(name + "(" + (location.begin.line + 1) + "," + (location.begin.column + 1) + "): " + type + ": " + message + "\n"));
    }

    static String text(String s) {
        return NL.equals("\n") ? s : s.replace("\n", NL);
    }

    static int atoi(String s) {
        int i = 0;
        int n = s.length();
        while (i < n && (s.charAt(i) == ' ' || (s.charAt(i) >= '\t' && s.charAt(i) <= '\r')))
            i++;
        boolean neg = false;
        if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
            neg = s.charAt(i) == '-';
            i++;
        }
        long v = 0;
        while (i < n && s.charAt(i) >= '0' && s.charAt(i) <= '9') {
            v = v * 10 + (s.charAt(i) - '0');
            if (v > 0x80000000L)
                v = 0x80000000L;
            i++;
        }
        v = neg ? -v : v;
        if (v > Integer.MAX_VALUE)
            return Integer.MAX_VALUE;
        return (int) v;
    }

    static boolean isAbsolutePath(String path) {
        return (path.length() >= 3 && Character.isLetter(path.charAt(0)) && path.charAt(1) == ':' && (path.charAt(2) == '/' || path.charAt(2) == '\\'))
            || (path.length() >= 1 && (path.charAt(0) == '/' || path.charAt(0) == '\\'));
    }

    static List<String> splitPath(String path) {
        List<String> components = new ArrayList<>();
        int pos = 0;
        int nextPos = indexOfSep(path, pos);
        while (nextPos >= 0) {
            components.add(path.substring(pos, nextPos));
            pos = nextPos + 1;
            nextPos = indexOfSep(path, pos);
        }
        if (pos < path.length())
            components.add(path.substring(pos));
        return components;
    }

    static int indexOfSep(String s, int from) {
        for (int i = from; i < s.length(); i++)
            if (s.charAt(i) == '/' || s.charAt(i) == '\\')
                return i;
        return -1;
    }

    static String normalizePath(String path) {
        List<String> components = splitPath(path);
        List<String> normalizedComponents = new ArrayList<>();
        boolean isAbsolute = isAbsolutePath(path);
        int startIndex = isAbsolute ? 1 : 0;
        for (int i = startIndex; i < components.size(); i++) {
            String component = components.get(i);
            if (component.equals("..")) {
                if (normalizedComponents.isEmpty()) {
                    if (!isAbsolute)
                        normalizedComponents.add("..");
                } else if (normalizedComponents.get(normalizedComponents.size() - 1).equals("..")) {
                    normalizedComponents.add("..");
                } else {
                    normalizedComponents.remove(normalizedComponents.size() - 1);
                }
            } else if (!component.isEmpty() && !component.equals(".")) {
                normalizedComponents.add(component);
            }
        }
        StringBuilder normalizedPath = new StringBuilder();
        if (isAbsolute) {
            normalizedPath.append(components.isEmpty() ? "" : components.get(0));
            normalizedPath.append('/');
        } else if (normalizedComponents.isEmpty() || !normalizedComponents.get(0).equals("..")) {
            normalizedPath.append("./");
        }
        for (int i = 0; i < normalizedComponents.size(); i++) {
            if (i != 0)
                normalizedPath.append('/');
            normalizedPath.append(normalizedComponents.get(i));
        }
        int len = normalizedPath.length();
        if (len >= 2 && normalizedPath.charAt(len - 1) == '.' && normalizedPath.charAt(len - 2) == '.')
            normalizedPath.append('/');
        return normalizedPath.toString();
    }

    static String getExtension(String path) {
        int dot = -1;
        for (int i = path.length() - 1; i >= 0; i--) {
            char c = path.charAt(i);
            if (c == '.' || c == '\\' || c == '/') {
                dot = i;
                break;
            }
        }
        if (dot < 0 || path.charAt(dot) != '.')
            return "";
        return path.substring(dot);
    }

    static void traverseDirectory(File dir, List<String> files, String prefix) {
        String[] names = dir.list();
        if (names == null)
            return;
        for (String n : names) {
            String full = prefix + "/" + n;
            File f = new File(dir, n);
            if (Files.isSymbolicLink(f.toPath()))
                continue;
            if (f.isDirectory())
                traverseDirectory(f, files, full);
            else {
                String ext = getExtension(full);
                if (ext.equals(".lua") || ext.equals(".luau"))
                    files.add(full);
            }
        }
    }

    static List<String> getSourceFiles(String[] argv) {
        List<String> files = new ArrayList<>();
        for (String arg : argv) {
            if (arg.equals("--program-args") || arg.equals("-a"))
                return files;
            if (arg.length() > 1 && arg.charAt(0) == '-')
                continue;
            String normalized = normalizePath(arg);
            File f = new File(normalized);
            if (f.isDirectory())
                traverseDirectory(f, files, normalized);
            else
                files.add(normalized);
        }
        return files;
    }

    static String readFile(String name) {
        byte[] data;
        try {
            data = Files.readAllBytes(new File(name).toPath());
        } catch (IOException | RuntimeException e) {
            return null;
        }
        String result = new String(data, StandardCharsets.ISO_8859_1);
        if (data.length > 2 && result.charAt(0) == '#' && result.charAt(1) == '!') {
            int nl = result.indexOf('\n');
            result = nl < 0 ? "" : result.substring(nl);
        }
        return result;
    }

    static double getClock() {
        return System.nanoTime() / 1e9;
    }

    static boolean compileFile(
        String name,
        CompileFormat format,
        GlobalOptions globalOptions,
        CompileStats stats,
        OutputStream out,
        PrintStream err,
        InputStream in
    ) throws IOException {
        double currts = getClock();

        String source = readFile(name);
        if (source == null) {
            err.print(text("Error opening " + name + "\n"));
            return false;
        }

        double now = getClock();
        stats.readTime += now - currts;
        currts = now;

        try {
            BytecodeBuilder bcb = new BytecodeBuilder();
            AstNameTable names = new AstNameTable();
            ParseOptions parseOptions = new ParseOptions();
            ParseResult result = Parser.parse(source, names, parseOptions);

            if (!result.errors.isEmpty())
                throw new ParseErrors(result.errors);

            stats.lines += result.lines;
            now = getClock();
            stats.parseTime += now - currts;
            currts = now;

            if (globalOptions.onlyParse)
                return true;

            Compiler.compileOrThrow(bcb, result, names, copts(globalOptions));
            byte[] bytecode = bcb.getBytecode();
            stats.bytecode += bytecode.length;
            now = getClock();
            stats.compileTime += now - currts;

            if (format == CompileFormat.Binary)
                out.write(bytecode);

            return true;
        } catch (ParseErrors e) {
            for (ParseError error : e.getErrors())
                report(err, name, error.getLocation(), "SyntaxError", error.what());
            return false;
        } catch (CompileError e) {
            report(err, name, e.getLocation(), "CompileError", e.what());
            return false;
        }
    }

    static void displayHelp(PrintStream out, String argv0) {
        out.print("Usage: " + argv0 + " [--mode] [options] [file list]" + NL);
        out.print(NL);
        out.print("Available modes:" + NL);
        out.print("   binary, text, remarks, codegen, codegenir, codegenasm, codegenverbose, codegennull, null" + NL);
        out.print(NL);
        out.print("Available options:" + NL);
        out.print("  -h, --help: Display this usage message." + NL);
        out.print("  -O<n>: compile with optimization level n (default 1, n should be between 0 and 2)." + NL);
        out.print("  -g<n>: compile with debug level n (default 1, n should be between 0 and 2)." + NL);
        out.print("  -t<n>: compile with type information level n (default 0, n should be between 0 and 1)." + NL);
        out.print("  --target=<target>: compile code for specific architecture (a64, x64, a64_nf, x64_ms)." + NL);
        out.print("  --timetrace: record compiler time tracing information into trace.json" + NL);
        out.print("  --record-stats=<granularity>: granularity of compilation stats (total, file, function)." + NL);
        out.print("  --bytecode-summary: Compute bytecode operation distribution." + NL);
        out.print("  --dump-constants: Dump constant table for each function (text mode only)." + NL);
        out.print("  --dump-regspills: include register spill events in codegen output." + NL);
        out.print("  --stats-file=<filename>: file in which compilation stats will be recored (default 'stats.json')." + NL);
        out.print("  --vector-lib=<name>: name of the library providing vector type operations." + NL);
        out.print("  --vector-ctor=<name>: name of the function constructing a vector value." + NL);
        out.print("  --vector-type=<name>: name of the vector type." + NL);
        out.print("  --only-parse: Only parse the input." + NL);
        out.print("  --parse-cst: Whether parser should parse CST in addition to AST." + NL);
        out.print(
            "  --fflags=<flags>: comma-separated list of fast flags to enable/disable (--fflags=true,false,LuauFlag1=true,LuauFlag2=false)." + NL
        );
    }

    public static int run(String[] argv, OutputStream out, PrintStream err, InputStream in) throws IOException {
        GlobalOptions globalOptions = new GlobalOptions();
        CompileFormat compileFormat = CompileFormat.Binary;
        PrintStream textOut = new PrintStream(out, true, StandardCharsets.ISO_8859_1);
        String recordStats = null;
        boolean bytecodeSummary = false;

        for (String arg : argv) {
            if (arg.equals("-h") || arg.equals("--help")) {
                displayHelp(textOut, "luau-compile");
                return 0;
            } else if (arg.startsWith("-O")) {
                int level = atoi(arg.substring(2));
                if (level < 0 || level > 2) {
                    err.print("Error: Optimization level must be between 0 and 2 inclusive." + NL);
                    return 1;
                }
                globalOptions.optimizationLevel = level;
            } else if (arg.startsWith("-g")) {
                int level = atoi(arg.substring(2));
                if (level < 0 || level > 2) {
                    err.print("Error: Debug level must be between 0 and 2 inclusive." + NL);
                    return 1;
                }
                globalOptions.debugLevel = level;
            } else if (arg.startsWith("-t")) {
                int level = atoi(arg.substring(2));
                if (level < 0 || level > 1) {
                    err.print("Error: Type info level must be between 0 and 1 inclusive." + NL);
                    return 1;
                }
                globalOptions.typeInfoLevel = level;
            } else if (arg.startsWith("--target=")) {
                String value = arg.substring(9);
                if (!value.equals("a64") && !value.equals("a64_nf") && !value.equals("x64") && !value.equals("x64_ms")) {
                    err.print("Error: unknown target" + NL);
                    return 1;
                }
            } else if (arg.equals("--timetrace")) {
                err.print("To run with --timetrace, Luau has to be built with LUAU_ENABLE_TIME_TRACE enabled" + NL);
                return 1;
            } else if (arg.startsWith("--record-stats=")) {
                String value = arg.substring(15);
                if (!value.equals("total") && !value.equals("file") && !value.equals("function")) {
                    err.print("Error: unknown 'granularity' for '--record-stats'." + NL);
                    return 1;
                }
                recordStats = value;
            } else if (arg.startsWith("--bytecode-summary")) {
                bytecodeSummary = true;
            } else if (arg.equals("--dump-constants") || arg.equals("--dump-regspills")) {
                continue;
            } else if (arg.startsWith("--stats-file=")) {
                if (arg.length() == 13) {
                    err.print("Error: filename missing for '--stats-file'." + NL + NL);
                    return 1;
                }
            } else if (arg.startsWith("--fflags=")) {
                continue;
            } else if (arg.startsWith("--vector-lib=")) {
                globalOptions.vectorLib = arg.substring(13);
            } else if (arg.startsWith("--vector-ctor=")) {
                globalOptions.vectorCtor = arg.substring(14);
            } else if (arg.startsWith("--vector-type=")) {
                globalOptions.vectorType = arg.substring(14);
            } else if (arg.startsWith("--parse-cst")) {
                globalOptions.parseCst = true;
            } else if (arg.startsWith("--only-parse")) {
                globalOptions.onlyParse = true;
            } else if (arg.length() > 2 && arg.charAt(0) == '-' && arg.charAt(1) == '-' && getCompileFormat(arg.substring(2)) != null) {
                compileFormat = getCompileFormat(arg.substring(2));
            } else if (arg.length() > 0 && arg.charAt(0) == '-') {
                err.print("Error: Unrecognized option '" + arg + "'." + NL + NL);
                displayHelp(textOut, "luau-compile");
                return 1;
            }
        }

        if (bytecodeSummary && !"function".equals(recordStats)) {
            err.print("'Error: Required '--record-stats=function' for '--bytecode-summary'." + NL);
            return 1;
        }

        if (compileFormat != CompileFormat.Binary && compileFormat != CompileFormat.Null) {
            err.print("Error: only binary and null modes are supported" + NL);
            return 1;
        }

        List<String> files = getSourceFiles(argv);
        CompileStats stats = new CompileStats();
        int failed = 0;
        for (String path : files)
            failed += compileFile(path, compileFormat, globalOptions, stats, out, err, in) ? 0 : 1;

        if (compileFormat == CompileFormat.Null) {
            textOut.print(
                String.format(
                    java.util.Locale.ROOT,
                    "Compiled %d KLOC into %d KB bytecode (read %.2fs, parse %.2fs, compile %.2fs)",
                    (int) (stats.lines / 1000),
                    (int) (stats.bytecode / 1024),
                    stats.readTime,
                    stats.parseTime,
                    stats.compileTime
                ) + NL
            );
        }

        out.flush();
        return failed != 0 ? 1 : 0;
    }

    public static void main(String[] args) throws Exception {
        OutputStream out = new BufferedOutputStream(new FileOutputStream(FileDescriptor.out), 1 << 16);
        PrintStream err = new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.ISO_8859_1);
        int[] code = {1};
        Throwable[] failure = {null};
        Thread worker = new Thread(null, () -> {
            try {
                code[0] = run(args, out, err, System.in);
            } catch (Throwable t) {
                failure[0] = t;
            }
        }, "luau-compile", 1L << 30);
        worker.start();
        worker.join();
        out.flush();
        err.flush();
        if (failure[0] != null) {
            failure[0].printStackTrace(err);
            System.exit(3);
        }
        System.exit(code[0]);
    }
}
