package ca.robotameri.ghost;

import android.os.Environment;

import java.io.File;
import java.io.FileOutputStream;

final class Docs {

    private Docs() {
    }

    private static void writeFile(File f, String text, boolean append) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f, append)) {
            o.write(text.getBytes("UTF-8"));
        }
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
