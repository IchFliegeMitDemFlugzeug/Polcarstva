package quest.story;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.joml.Matrix4f;

/** Кадры оригинальных BBModel: заранее рассчитанные матрицы частей и именованные клипы. */
final class Rig {
    record Clip(int frames, int ticksPerFrame, float[][] matrices) {}
    final String[] parts;
    final Map<String, Clip> clips;

    Rig(String id) throws IOException {
        // Файлы с геометрией и кадрами находятся отдельно от плагина; при смене модели не нужен новый движок.
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(
                 Files.newInputStream(Path.of("story", "rigs", id + ".bin.gz")))))) {
            int n = in.readUnsignedShort(), clipCount = in.readUnsignedShort();
            if (n < 1 || n > 1024 || clipCount < 1 || clipCount > 128) throw new IOException("Некорректный rig " + id);
            parts = new String[n];
            for (int i=0; i<n; i++) parts[i] = in.readUTF();
            clips = new LinkedHashMap<>();
            for (int i=0; i<clipCount; i++) {
                String name = in.readUTF();
                int frames = in.readUnsignedShort(), step = in.readUnsignedShort();
                if (frames < 2 || frames > 10000 || step < 1) throw new IOException("Некорректный клип " + name);
                float[][] mat = new float[frames][n*12];
                for (float[] frame : mat) for (int j=0; j<frame.length; j++) {
                    frame[j] = in.readFloat();
                    if (!Float.isFinite(frame[j])) throw new IOException("Некорректная матрица");
                }
                clips.put(name, new Clip(frames,step,mat));
            }
            if (!clips.containsKey("idle") || in.read()!=-1) throw new IOException("Некорректный rig " + id);
        }
    }

    int duration(String clip) { Clip c=clips.get(clip); return (c.frames()-1)*c.ticksPerFrame(); }

    /** Матрица JOML записана столбцами: 3 строки каждого из 4 столбцов, последняя строка [0,0,0,1]. */
    Matrix4f matrix(String clip, int tick, int part, Matrix4f placement, boolean loop) {
        Clip c=clips.get(clip);
        int frame=loop?Math.floorMod(tick/c.ticksPerFrame(),c.frames()-1):Math.min(c.frames()-1,Math.max(0,tick/c.ticksPerFrame()));
        float[] a=c.matrices()[frame];
        int i=part*12;
        return new Matrix4f(placement).mul(new Matrix4f(
            a[i],a[i+1],a[i+2],0, a[i+3],a[i+4],a[i+5],0,
            a[i+6],a[i+7],a[i+8],0, a[i+9],a[i+10],a[i+11],1));
    }
}
