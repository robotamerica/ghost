package ca.robotameri.ghost;

import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

final class Docs {

    private Docs() {
    }

    private static void writeFile(File f, String text, boolean append) throws Exception {
        if (append && f.isFile() && f.length() > 0) {
            try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r")) {
                r.seek(f.length() - 1);
                if (r.read() != '\n') text = "\n" + text;
            }
        }
        try (FileOutputStream o = new FileOutputStream(f, append)) {
            o.write(text.getBytes("UTF-8"));
        }
    }

    @SuppressWarnings("deprecation")
    private static File base() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "ghost");
    }

    static String read(String rel) {
        try {
            if (rel == null || rel.contains("..")) return null;
            File f = new File(base(), rel);
            if (!f.isFile()) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            }
            return bo.toString("UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    static String list(String dir) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            if (dir == null || dir.contains("..")) return "[]";
            String[] names = new File(base(), dir).list();
            if (names != null) {
                java.util.Arrays.sort(names);
                for (int i = names.length - 1; i >= 0; i--) a.put(names[i]);
            }
        } catch (Exception ignored) {
        }
        return a.toString();
    }

    @SuppressWarnings("deprecation")
    static String write(String rel, String text, boolean append) {
        try {
            if (rel == null || rel.contains("..")) return "";
            File base = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "ghost");
            File f = new File(base, rel);
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            try {
                writeFile(f, text, append);
                return f.getAbsolutePath();
            } catch (Exception first) {
                String n = f.getName();
                int dot = n.lastIndexOf('.');
                String alt = (dot > 0 ? n.substring(0, dot) : n) + "-" + (System.currentTimeMillis() % 100000) + (dot > 0 ? n.substring(dot) : "");
                File g = new File(dir, alt);
                writeFile(g, text, false);
                return g.getAbsolutePath();
            }
        } catch (Exception e) {
            return "";
        }
    }
}
