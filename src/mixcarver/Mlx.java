package mixcarver;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

/** A second engine for stems, only for Apple chips: demucs-mlx, a port of the same Demucs models to Apple's MLX. Faster, but a small project, so it is an extra to switch on. */
final class Mlx {
    private Mlx() { }

    static final String VERSION = "1.6.1"; // fixed, because RUN uses an inside part of it for the progress

    /** Chosen by the user. */
    static volatile boolean chosen;

    private static Path site() { return Stems.DIR.resolve("env-mlx"); }
    private static Path ready() { return Stems.DIR.resolve("ready-mlx.txt"); }

    static boolean installed() {
        try { return Os.MAC && Stems.installed() && Files.readString(ready()).strip().equals("demucs-mlx " + VERSION); } catch (IOException e) { return false; }
    }

    /** True if songs will be split with this engine. */
    static boolean use(Stems.Card c) { return chosen && Stems.gpu(c) && installed(); }

    /** Gives the chip its work in the smallest pieces. Slower, but macOS stops a program whose piece takes the chip too long. Stays on once that has happened. */
    static volatile boolean gentle;

    /** Runs one of the scripts here, and once more gently if the chip gave up. "again" is called before the second try. */
    static void run(List<String> cmd, Runnable again, Consumer<String> onLine, Consumer<String> onErr, BooleanSupplier cancel) throws IOException, InterruptedException {
        try { Tools.run(cmd, env(), onLine, onErr, cancel); }
        catch (IOException e) {
            if (gentle || !String.valueOf(e.getMessage()).contains("[METAL]")) throw e;
            gentle = true;
            again.run();
            Tools.run(cmd, env(), onLine, onErr, cancel);
        }
    }

    static Map<String, String> env() {
        Map<String, String> m = Stems.env();
        m.put("PYTHONPATH", site().toString());
        m.put("DEMUCS_MLX_CACHE_DIR", Stems.DIR.resolve("models").resolve("mlx").toString());
        m.put("MIXCARVER_BATCH", gentle ? "1" : "auto");
        if (gentle) { m.put("MLX_MAX_OPS_PER_BUFFER", "8"); m.put("MLX_MAX_MB_PER_BUFFER", "16"); }
        return m;
    }

    /** Needs the normal stems add-on, whose Python it runs on. */
    static void install(Consumer<String> status, BooleanSupplier cancel) throws IOException, InterruptedException {
        Files.deleteIfExists(ready());
        Exporter.deleteTree(site());
        if (Tools.find("uv") == null) Tools.install("uv", (s, p) -> status.accept(s));
        String uv = Tools.need("uv").toString(), python = Stems.python().toString();
        try {
            status.accept("Getting demucs-mlx…");
            Tools.run(List.of(uv, "pip", "install", "--python", python, "--target", site().toString(), "--only-binary", ":all:", "demucs-mlx==" + VERSION), Stems.env(), l -> { }, l -> { }, cancel);
            Tools.run(List.of(uv, "cache", "clean"), Stems.env(), l -> { }, l -> { }, cancel);
            status.accept("Getting its model and measuring the speed…");
            run(List.of(Stems.python().toString(), "-c", WARM), () -> { }, l -> { }, l -> { }, cancel);
            Stems.Speed s = measure("", cancel);
            Files.writeString(ready(), "demucs-mlx " + VERSION + "\n");
            Stems.keep(s);
        } catch (IOException | InterruptedException e) { Files.deleteIfExists(ready()); Exporter.deleteTree(site()); throw e; }
    }

    /** Gets the model and splits a minute, not timed: the first round of this size after installing does work that later ones don't, which took 2 minutes on a slow Mac. */
    private static final String WARM = """
            import os
            import numpy as np
            from demucs_mlx.api import Separator
            s = Separator('htdemucs', batch_size=os.environ['MIXCARVER_BATCH'])
            s.separate_tensor((np.random.default_rng(1).standard_normal((2, 44100 * 60)) * 0.1).astype('float32'))
            """;

    /** Times a minute of noise, after one round to warm up. */
    static Stems.Speed measure(String name, BooleanSupplier cancel) throws IOException, InterruptedException {
        double[] t = new double[2];
        boolean[] got = {false};
        run(List.of(Stems.python().toString(), "-c", """
                import os, time
                a = time.time()
                import numpy as np
                from demucs_mlx.api import Separator
                b = time.time()
                Separator('htdemucs') # downloads the model the first time, which must not count
                c = time.time()
                s = Separator('htdemucs', batch_size=os.environ['MIXCARVER_BATCH'])
                load = b - a + time.time() - c
                x = (np.random.default_rng(1).standard_normal((2, 44100 * 60)) * 0.1).astype('float32')
                def go():
                    b = time.time()
                    s.separate_tensor(x)
                    return time.time() - b
                w = go()
                n = min(go(), go())
                print('SPEED', load + max(0, w - n), n)
                """), () -> { }, l -> { if (l.startsWith("SPEED ")) { String[] p = l.split(" "); t[0] = Double.parseDouble(p[1]); t[1] = Double.parseDouble(p[2]); got[0] = true; } }, l -> { }, cancel);
        if (!got[0]) throw new IOException("The speed couldn't be measured.");
        return new Stems.Speed(name, t[0] + 1, t[1]);
    }

    /** Does what the demucs command does for these files: the same folders and names, 32-bit float, and "NN%|" on stderr for each round through a song. */
    static List<String> command(Stems.Kind k, Stems.Quality q, Path out, List<String> wavs) {
        List<String> c = new ArrayList<>(List.of(Stems.python().toString(), "-c", RUN, k.model, String.valueOf(q.shifts), q.overlap, k == Stems.Kind.VOCALS ? "vocals" : "all", out.resolve(k.model).toString()));
        c.addAll(wavs);
        return c;
    }

    static final String RUN = """
            import os, struct, sys
            import numpy as np

            model, shifts, overlap, want, out = sys.argv[1], int(sys.argv[2]), float(sys.argv[3]), sys.argv[4], sys.argv[5]

            def read(path):
                # 32-bit float WAV, as made by ffmpeg
                with open(path, 'rb') as f:
                    head = f.read(12)
                    assert head[:4] == b'RIFF' and head[8:] == b'WAVE', 'not a WAV file'
                    while True:
                        name, size = struct.unpack('<4sI', f.read(8))
                        if name == b'data': break
                        f.seek(size + size % 2, 1)
                    x = np.frombuffer(f.read(), dtype='<f4')
                return x[:len(x) // 2 * 2].reshape(-1, 2).T

            def write(path, x):
                data = np.ascontiguousarray(np.asarray(x, dtype='<f4').T).tobytes()
                size = min(len(data), 0xFFFFFFFF - 50)
                with open(path, 'wb') as f:
                    f.write(struct.pack('<4sI4s4sIHHIIHH4sI', b'RIFF', 36 + size, b'WAVE', b'fmt ', 16, 3, 2, 44100, 44100 * 8, 8, 32, b'data', size))
                    f.write(data)

            def say(p):
                sys.stderr.write('%d%%|\\n' % p)
                sys.stderr.flush()

            going = False
            def step():
                # called by the library before each piece of work; its own progress bar is off as soon as shifts are used
                global going
                v = sys._getframe(1).f_locals
                if 'b_idx' not in v: return
                n, i = len(v['batches_indices']), v['b_idx']
                if i == 0 and going: say(100)
                going = True
                say(min(99, int(100 * i / n)))

            if __name__ == '__main__':
                import mlx.core as mx
                from demucs_mlx.api import Separator
                from demucs_mlx.apply_mlx import apply_model
                s = Separator(model, shifts=shifts, overlap=overlap, batch_size=os.environ['MIXCARVER_BATCH'])
                for path in sys.argv[6:]:
                    mix = mx.array(read(path))
                    got = apply_model(s.model, mix[None, ...], shifts=shifts, split=True, overlap=overlap, batch_size=s.batch_size, _check_cancel=step)
                    mx.eval(got)
                    got = np.asarray(got[0])
                    parts = dict(zip(s.model.sources, got))
                    if want == 'vocals':
                        parts = {'vocals': parts['vocals'], 'no_vocals': sum(v for k, v in parts.items() if k != 'vocals')}
                    folder = os.path.join(out, os.path.splitext(os.path.basename(path))[0])
                    os.makedirs(folder, exist_ok=True)
                    for name, x in parts.items(): write(os.path.join(folder, name + '.wav'), x)
                    say(100)
                    going = False
                    mx.clear_cache()
            """;
}
