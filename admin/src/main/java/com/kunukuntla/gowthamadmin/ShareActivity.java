package com.kunukuntla.gowthamadmin;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 📷 WhatsApp (or the gallery) → Share → Gowtham Admin: the photos of ONE person, into one card
 * on the Sevak Registry's Batch page. The photos are copied into the app's own cache (so nothing
 * depends on the sharing app's short-lived permission), then the registry opens - the same one
 * each time, so person after person fills the next card of the same batch.
 *
 * <p>Several photos at once (the gallery): straight into a card. ONE photo (WhatsApp shares only
 * one at a time): it waits with the person's other photos, and a small box over WhatsApp says how
 * many are waiting - MORE PHOTOS (share the next one the same way) or PUT IN CARD (all of them
 * into one card). Signed out of the admin app: nothing is added (sign in first).
 */
public class ShareActivity extends Activity {

    /** Bigger than this, a photo is made smaller (long side {@link #MAX_SIDE}) before it is passed on. */
    static final int SHRINK_OVER = 5 * 1024 * 1024;
    static final int MAX_SIDE = 3000;
    /** A file bigger than this is not a photo anyone needs here (and would run the phone out of memory). */
    private static final int TOO_BIG = 40 * 1024 * 1024;
    /** cache/shared/pending: the photos of the person being shared one at a time, until PUT IN CARD. */
    static final String PILE = "pending";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) { // made again by Android (the app was closed meanwhile): share once more if it's missing
            finish();
            return;
        }
        if (Session.refresh(this).isEmpty()) {
            toast("Sign in to Gowtham Admin first, then share the photos again");
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
            return;
        }
        List<Uri> uris = shared(getIntent());
        if (uris.isEmpty()) {
            toast("No photos came with that share");
            finish();
            return;
        }
        File root = new File(getCacheDir(), "shared");
        File pile = new File(root, PILE);
        sweep(root);
        // One photo (WhatsApp), or more while some are already waiting: collected for this person.
        boolean collect = uris.size() == 1 || !photos(pile).isEmpty();
        if (!collect) toast("📷 Adding " + uris.size() + " photos to Batch…");
        new Thread(() -> {
            ArrayList<String> paths = copy(uris, root);
            int waiting = collect && !paths.isEmpty() ? addToPile(paths, pile) : 0;
            runOnUiThread(() -> {
                if (paths.isEmpty()) {
                    toast("Couldn't read those photos - try sharing them again");
                    finish();
                } else if (collect) {
                    ask(pile, waiting);
                } else {
                    open(paths);
                    finish();
                }
            });
        }).start();
    }

    /** Into the registry: the one already open stays (same batch, next card); else it opens. */
    private void open(ArrayList<String> paths) {
        startActivity(new Intent(this, RegistryActivity.class)
                .putStringArrayListExtra(RegistryActivity.EXTRA_SHARED, paths)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    /** The small box over WhatsApp: how many photos of this person are waiting; more, or into a card. */
    private void ask(File pile, int n) {
        if (isFinishing() || isDestroyed()) { // Back while it was being copied: kept, no box
            toast("📷 Kept (" + n + " waiting) - share the next photo of this person");
            return;
        }
        android.app.AlertDialog d =new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("📷 " + n + (n == 1 ? " photo" : " photos") + " of this person")
                .setMessage("WhatsApp shares one photo at a time. Share this person's next photo the same way "
                        + "and it is added here.\n\nAll of them shared? Tap PUT IN CARD - they all go into one card on Batch.")
                .setPositiveButton("Put in card", (x, w) -> putInCard(pile))
                .setNegativeButton("More photos", (x, w) -> toast("📷 Kept - now share the next photo of this person"))
                .create();
        d.setOnDismissListener(x -> finish()); // also on Back / a tap outside: the photos stay waiting
        d.show();
    }

    /** All the waiting photos, in the order they were shared, into one card. */
    private void putInCard(File pile) {
        File ready = new File(pile.getParentFile(), String.valueOf(System.currentTimeMillis()));
        ArrayList<String> paths = new ArrayList<>();
        if (pile.renameTo(ready)) for (File f : photos(ready)) paths.add(f.getAbsolutePath());
        if (paths.isEmpty()) toast("Those photos are gone - share them again");
        else open(paths);
    }

    /** This share's photos join the waiting ones (numbered on from them): how many are waiting now. */
    static int addToPile(List<String> paths, File pile) {
        //noinspection ResultOfMethodCallIgnored
        pile.mkdirs();
        int n = photos(pile).size();
        File from = null;
        for (String p : paths) {
            File f = new File(p);
            from = f.getParentFile();
            File to = new File(pile, (++n) + "-" + f.getName().replaceFirst("^\\d+-", ""));
            if (!f.renameTo(to)) n--;
        }
        if (from != null && !from.equals(pile)) RegistryActivity.deleteTree(from);
        return photos(pile).size();
    }

    /** The photos in a folder, in the order they were shared (the number in front of each name). */
    static List<File> photos(File dir) {
        File[] in = dir.listFiles(File::isFile);
        List<File> out = new ArrayList<>();
        if (in != null) java.util.Collections.addAll(out, in);
        out.sort(java.util.Comparator.comparingInt(ShareActivity::number));
        return out;
    }

    private static int number(File f) {
        String s = f.getName();
        int dash = s.indexOf('-');
        try {
            return dash > 0 ? Integer.parseInt(s.substring(0, dash)) : Integer.MAX_VALUE;
        } catch (NumberFormatException e) {
            return Integer.MAX_VALUE;
        }
    }

    /**
     * The photos in a share: one (SEND) or several (SEND_MULTIPLE), from the extras or the clip.
     * Only content:// ones (what WhatsApp and galleries send): a file:// one could point into
     * this app's own private files.
     */
    @SuppressWarnings("deprecation")
    static List<Uri> shared(Intent in) {
        List<Uri> all = new ArrayList<>(), out = new ArrayList<>();
        if (in == null) return out;
        String action = in.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            Uri u = Build.VERSION.SDK_INT >= 33 ? in.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class)
                    : (Uri) in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) all.add(u);
        } else if (Intent.ACTION_SEND_MULTIPLE.equals(action)) {
            ArrayList<Uri> list = Build.VERSION.SDK_INT >= 33 ? in.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri.class)
                    : in.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list != null) for (Uri u : list) if (u != null) all.add(u);
        }
        if (all.isEmpty() && in.getClipData() != null) {
            for (int i = 0; i < in.getClipData().getItemCount(); i++) {
                Uri u = in.getClipData().getItemAt(i).getUri();
                if (u != null) all.add(u);
            }
        }
        for (Uri u : all) {
            if ("content".equalsIgnoreCase(u.getScheme()) && !out.contains(u)) out.add(u);
        }
        return out;
    }

    /** Each photo into cache/shared/<now>/ (made smaller if huge): the paths, in order. */
    private ArrayList<String> copy(List<Uri> uris, File root) {
        File dir = new File(root, String.valueOf(System.currentTimeMillis()));
        ArrayList<String> paths = new ArrayList<>();
        if (!dir.mkdirs() && !dir.isDirectory()) return paths;
        int n = 0;
        for (Uri u : uris) {
            try {
                String mime = getContentResolver().getType(u);
                byte[] raw = read(u);
                if (raw == null) continue;
                byte[] ready = prepare(raw, mime);
                if (ready == null) continue;
                boolean asIs = ready == raw;
                String ext = asIs ? ext(mime) : "jpg";
                File f = new File(dir, (++n) + "-" + base(name(u), n) + "." + ext);
                try (FileOutputStream o = new FileOutputStream(f)) {
                    o.write(ready);
                }
                paths.add(f.getAbsolutePath());
            } catch (Exception | OutOfMemoryError e) {
                // that one photo is left out; the rest still go in
            }
        }
        return paths;
    }

    private byte[] read(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            int r, total = 0;
            while ((r = in.read(buf)) > 0) {
                total += r;
                if (total > TOO_BIG) return null;
                bo.write(buf, 0, r);
            }
            return bo.toByteArray();
        }
    }

    /**
     * As it came (a JPEG / PNG / WebP up to {@link #SHRINK_OVER}: the page reads those itself), else
     * turned the right way up, its long side at most {@link #MAX_SIDE}, as a JPEG (also for HEIC and
     * other kinds the page can't read). Null if it isn't a picture at all.
     */
    static byte[] prepare(byte[] raw, String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        boolean pageReads = m.equals("image/jpeg") || m.equals("image/jpg") || m.equals("image/png") || m.equals("image/webp");
        if (pageReads && raw.length <= SHRINK_OVER) return raw;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return pageReads ? raw : null;
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length, d);
        if (bm == null) return pageReads ? raw : null;
        float scale = Math.min(1f, (float) MAX_SIDE / Math.max(bm.getWidth(), bm.getHeight()));
        Matrix mx = new Matrix();
        if (scale < 1f) mx.postScale(scale, scale);
        int turn = turn(raw);
        if (turn != 0) mx.postRotate(turn);
        Bitmap out = mx.isIdentity() ? bm : Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), mx, true);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        out.compress(Bitmap.CompressFormat.JPEG, 90, bo);
        if (out != bm) out.recycle();
        bm.recycle();
        return bo.toByteArray();
    }

    /** How far the camera said to turn the photo (its EXIF note), in degrees. */
    private static int turn(byte[] raw) {
        try {
            int o = new ExifInterface(new ByteArrayInputStream(raw))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            return o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                    : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String ext(String mime) {
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        return m.equals("image/png") ? "png" : m.equals("image/webp") ? "webp" : "jpg";
    }

    /** The file's own name (without its ending), made safe for a file name; else photo-N. */
    private String name(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (Exception ignored) {
        }
        return "";
    }

    static String base(String name, int n) {
        String s = name == null ? "" : name.replaceAll("\\.[A-Za-z0-9]{1,5}$", "").replaceAll("[^A-Za-z0-9 _-]", "_").trim();
        if (s.length() > 40) s = s.substring(0, 40);
        return s.isEmpty() ? "photo-" + n : s;
    }

    /**
     * Shares older than 2 hours: deleted (the registry deletes its own once they are in a card), and
     * so are photos left waiting that long (2 hours after the last one was added).
     */
    private static void sweep(File root) {
        File[] old = root.listFiles();
        if (old == null) return;
        long cut = System.currentTimeMillis() - 2 * 3600_000L;
        for (File d : old) {
            if (d.lastModified() < cut) RegistryActivity.deleteTree(d);
        }
    }

    private void toast(String s) {
        Toast.makeText(getApplicationContext(), s, Toast.LENGTH_SHORT).show();
    }
}
