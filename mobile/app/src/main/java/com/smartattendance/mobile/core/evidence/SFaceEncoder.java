package com.smartattendance.mobile.core.evidence;

import android.content.Context;
import android.graphics.*;

import ai.onnxruntime.*;

import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceLandmark;

import java.io.*;
import java.nio.FloatBuffer;
import java.util.*;

final class SFaceEncoder implements AutoCloseable {
    static final String VERSION = "sface-2021dec-mlkit5-v1";
    private final Context context;
    private OrtSession session;
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();

    SFaceEncoder(Context context) {
        this.context = context.getApplicationContext();
    }

    static final class PoorFrame extends IOException {
        PoorFrame(String hint) { super(hint); }
    }

    float[] prepare(Bitmap frame, Face face) throws PoorFrame {
        int[] ids = {
            FaceLandmark.RIGHT_EYE,
            FaceLandmark.LEFT_EYE,
            FaceLandmark.NOSE_BASE,
            FaceLandmark.MOUTH_RIGHT,
            FaceLandmark.MOUTH_LEFT
        };
        PointF[] points = new PointF[5];
        for (int i = 0; i < points.length; i++) {
            FaceLandmark landmark = face.getLandmark(ids[i]);
            if (landmark == null) throw new PoorFrame("Giữ khuôn mặt trọn trong khung");
            points[i] = landmark.getPosition();
        }
        if (points[0].x > points[1].x) Collections.swap(Arrays.asList(points), 0, 1);
        if (points[3].x > points[4].x) Collections.swap(Arrays.asList(points), 3, 4);
        float[] x = {38.2946f, 73.5318f, 56.0252f, 41.5493f, 70.7299f};
        float[] y = {51.6963f, 51.5014f, 71.7366f, 92.3655f, 92.2041f};
        float px = 0, py = 0, tx = 0, ty = 0;
        for (int i = 0; i < 5; i++) {
            px += points[i].x / 5;
            py += points[i].y / 5;
            tx += x[i] / 5;
            ty += y[i] / 5;
        }
        float a = 0, b = 0, norm = 0;
        for (int i = 0; i < 5; i++) {
            float u = points[i].x - px, v = points[i].y - py;
            a += u * (x[i] - tx) + v * (y[i] - ty);
            b += u * (y[i] - ty) - v * (x[i] - tx);
            norm += u * u + v * v;
        }
        if (norm < 1) throw new PoorFrame("Nhìn thẳng vào camera");
        a /= norm;
        b /= norm;
        Matrix align = new Matrix();
        align.setValues(
                new float[] {a, -b, tx - a * px + b * py, b, a, ty - b * px - a * py, 0, 0, 1});
        Bitmap crop = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888);
        new Canvas(crop).drawBitmap(frame, align, new Paint(Paint.FILTER_BITMAP_FLAG));
        int size = 112 * 112;
        int[] pixels = new int[size];
        crop.getPixels(pixels, 0, 112, 0, 0, 112, 112);
        crop.recycle();
        float[] rgb = new float[size * 3];
        for (int i = 0; i < size; i++) {
            rgb[i] = Color.red(pixels[i]);
            rgb[size + i] = Color.green(pixels[i]);
            rgb[2 * size + i] = Color.blue(pixels[i]);
        }
        Arrays.fill(pixels, 0);
        double sum = 0, edges = 0;
        for (int i = 0; i < size; i++) {
            float luminance = (rgb[i] + rgb[size + i] + rgb[2 * size + i]) / 3;
            sum += luminance;
            if (i % 112 != 0)
                edges +=
                        Math.abs(
                                luminance
                                        - (rgb[i - 1] + rgb[size + i - 1] + rgb[2 * size + i - 1])
                                                / 3);
        }
        String hint = null;
        if (sum / size < 30) hint = "Di chuyển đến nơi sáng hơn";
        else if (sum / size > 235) hint = "Tránh ánh sáng chiếu trực tiếp";
        else if (edges / size < 1.5) hint = "Giữ điện thoại ổn định để ảnh rõ hơn";
        if (hint != null) {
            Arrays.fill(rgb, 0);
            throw new PoorFrame(hint);
        }
        return rgb;
    }

    synchronized List<Float> encode(FaceFrameWindow frames) throws IOException, OrtException {
        if (!frames.full()) throw new IllegalArgumentException();
        float[][] samples = new float[FaceTemplate.COUNT][];
        try {
            for (int i = 0; i < samples.length; i++) samples[i] = infer(frames.get(i));
            List<Float> vector = FaceTemplate.aggregate(samples);
            if (vector == null) throw new PoorFrame("Giữ yên và nhìn thẳng để quét lại");
            return vector;
        } finally {
            for (float[] sample : samples) if (sample != null) Arrays.fill(sample, 0);
            frames.clear();
        }
    }

    private float[] infer(float[] rgb) throws IOException, OrtException {
        if (session == null) {
            File model = new File(context.getCodeCacheDir(), VERSION + ".onnx");
            if (!model.isFile()) {
                File tmp = File.createTempFile("sface", ".part", context.getCodeCacheDir());
                try (InputStream src = context.getAssets().open("sface/sface.onnx");
                        OutputStream dst = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = src.read(buf)) != -1) dst.write(buf, 0, n);
                }
                java.nio.file.Files.move(
                        tmp.toPath(), model.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }
            try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
                session = env.createSession(model.getAbsolutePath(), options);
            }
        }
        try (OnnxTensor tensor =
                        OnnxTensor.createTensor(
                                env, FloatBuffer.wrap(rgb), new long[] {1, 3, 112, 112});
                OrtSession.Result result =
                        session.run(
                                Collections.singletonMap(
                                        session.getInputNames().iterator().next(), tensor))) {
            float[] values = ((float[][]) result.get(0).getValue())[0];
            if (values.length != 128) throw new IOException("Sai kích thước mẫu");
            return values;
        }
    }

    public synchronized void close() {
        if (session != null)
            try {
                session.close();
            } catch (OrtException ignored) {
            }
    }
}
