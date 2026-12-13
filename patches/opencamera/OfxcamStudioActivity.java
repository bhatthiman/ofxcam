package net.sourceforge.opencamera;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;

/**
 * ofxcam Studio: deterministic still-image effects, added as an Open Camera extension.
 * Original Open Camera camera pipeline remains untouched.
 */
public class OfxcamStudioActivity extends Activity {
    private static final int PICK_IMAGE = 4107;
    private Bitmap source;
    private Bitmap result;
    private EffectImageView preview;
    private TextView status;
    private TextView valueLabel;
    private String effect = "Zoom Burst";
    private float strength = 1.6f;
    private int frames = 72;
    private float centreX = 0.5f, centreY = 0.5f;
    private boolean outward = false;
    private boolean clockwise = true;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(0xff101820);
        getWindow().setNavigationBarColor(0xff101820);
        buildUi();
    }

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView text(String value, int size) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(0xffffffff);
        t.setPadding(dp(4), dp(5), dp(4), dp(5)); return t;
    }
    private Button button(String label) {
        Button b = new Button(this); b.setText(label); b.setAllCaps(false); return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff101820); root.setPadding(dp(14), dp(10), dp(14), dp(10));
        TextView title = text("ofxcam  /  STUDIO", 20); title.setTypeface(null, 1); root.addView(title);
        status = text("Import a photo. Tap the image to position the effect centre.", 12); status.setTextColor(0xff91d5c3); root.addView(status);

        FrameLayout imageFrame = new FrameLayout(this);
        imageFrame.setBackgroundColor(0xff1b2a34);
        preview = new EffectImageView(this);
        imageFrame.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams imageLp = new LinearLayout.LayoutParams(-1, 0, 1f);
        imageLp.topMargin = dp(8); imageLp.bottomMargin = dp(8); root.addView(imageFrame, imageLp);

        LinearLayout importRow = new LinearLayout(this);
        Button importButton = button("Import photo"); importButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.setType("image/*"); intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, PICK_IMAGE);
        });
        importRow.addView(importButton, new LinearLayout.LayoutParams(0, -2, 1f));
        Button save = button("Save result"); save.setOnClickListener(v -> saveResult());
        importRow.addView(save, new LinearLayout.LayoutParams(0, -2, 1f)); root.addView(importRow);

        LinearLayout choices = new LinearLayout(this);
        String[] names = {"Zoom Burst", "Spiral", "Spin"};
        for (String name : names) {
            Button b = button(name); b.setTextSize(12); b.setOnClickListener(v -> {
                effect = name.equals("Spiral") ? "Spiral Zoom Burst" : name;
                strength = effect.equals("Spin") ? 25f : 1.6f;
                valueLabel.setText(effect.equals("Spin") ? "Angle · 25°" : "Strength · 1.60×");
                updatePreview(); updateStatus();
            });
            choices.addView(b, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        root.addView(choices);

        valueLabel = text("Strength · 1.60×", 13); root.addView(valueLabel);
        SeekBar amount = new SeekBar(this); amount.setMax(100);
        amount.setProgress(24);
        amount.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int p, boolean user) {
                strength = effect.equals("Spin") ? 5f + p * 1.75f : 1.15f + p * 0.0185f;
                valueLabel.setText(effect.equals("Spin") ? "Angle · " + Math.round(strength) + "°" : String.format(java.util.Locale.US, "Strength · %.2f×", strength));
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        root.addView(amount);

        LinearLayout options = new LinearLayout(this);
        Button direction = button("Direction: Inward"); direction.setOnClickListener(v -> {
            outward = !outward; direction.setText("Direction: " + (outward ? "Outward" : "Inward"));
        });
        Button spinDirection = button("Spin: Clockwise"); spinDirection.setOnClickListener(v -> {
            clockwise = !clockwise; spinDirection.setText("Spin: " + (clockwise ? "Clockwise" : "Anticlockwise"));
        });
        options.addView(direction, new LinearLayout.LayoutParams(0, -2, 1f));
        options.addView(spinDirection, new LinearLayout.LayoutParams(0, -2, 1f)); root.addView(options);

        Button apply = button("Apply effect"); apply.setOnClickListener(v -> applyEffect()); root.addView(apply);
        setContentView(root);
        preview.setOnCentreChanged((x, y) -> { centreX = x; centreY = y; updateStatus(); });
        updateStatus();
    }

    private void updateStatus() {
        if (source != null) status.setText(String.format(java.util.Locale.US, "%s · centre %.2f, %.2f", effect, centreX, centreY));
    }
    private void updatePreview() {
        if (preview != null) preview.setImage(result != null ? result : source, centreX, centreY);
    }

    @Override protected void onActivityResult(int request, int resultCode, Intent data) {
        super.onActivityResult(request, resultCode, data);
        if (request != PICK_IMAGE || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Uri uri = data.getData();
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, bounds); }
            int sample = 1, max = Math.max(bounds.outWidth, bounds.outHeight);
            while (max / sample > 4096) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options(); opts.inSampleSize = sample; opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { source = BitmapFactory.decodeStream(in, null, opts); }
            result = null; centreX = centreY = 0.5f;
            preview.setImage(source, centreX, centreY); status.setText("Loaded " + source.getWidth() + " × " + source.getHeight());
        } catch (Exception e) { Toast.makeText(this, "Import failed: " + e.getMessage(), Toast.LENGTH_LONG).show(); }
    }

    private void applyEffect() {
        if (source == null) { Toast.makeText(this, "Import a photo first", Toast.LENGTH_SHORT).show(); return; }
        status.setText("Processing…");
        new Thread(() -> {
            Bitmap output;
            if (effect.equals("Spin")) output = spin(source, centreX, centreY, strength, 24, clockwise);
            else if (effect.equals("Spiral Zoom Burst")) output = spiral(source, centreX, centreY, strength, 24, 30, outward);
            else output = zoomBurst(source, centreX, centreY, strength, 72, outward);
            runOnUiThread(() -> { result = output; preview.setImage(result, centreX, centreY); status.setText("Effect ready · tap image to change centre"); });
        }).start();
    }

    private static Rect crop(int w, int h, float px, float py, float scale) {
        float cw = w / scale, ch = h / scale, fx = px * w, fy = py * h;
        float left = Math.max(0f, Math.min(w - cw, fx - fx / scale));
        float top = Math.max(0f, Math.min(h - ch, fy - fy / scale));
        return new Rect((int)Math.floor(left), (int)Math.floor(top),
                Math.max(1, (int)Math.ceil(left + cw)), Math.max(1, (int)Math.ceil(top + ch)));
    }
    private static float zoomScale(int i, int n, float strength, boolean outward) {
        float t = i / (float)(n - 1), a = outward ? strength : 1f, b = outward ? 1f : strength;
        return (float)(a * Math.pow(b / a, t));
    }
    private static Paint paint(int alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); p.setAlpha(alpha); return p;
    }
    private static Bitmap zoomBurst(Bitmap src, float px, float py, float strength, int iterations, boolean outward) {
        int w = src.getWidth(), h = src.getHeight(), n = Math.max(24, Math.min(120, iterations));
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out);
        Rect dst = new Rect(0, 0, w, h);
        for (int i=0; i<n; i++) c.drawBitmap(src, crop(w,h,px,py,zoomScale(i,n,strength,outward)), dst, paint(Math.max(1, Math.round(255f/(i+1)))));
        Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG); highlight.setAlpha(31); highlight.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        c.drawBitmap(src, 0, 0, highlight);
        return out;
    }
    private static Bitmap spiral(Bitmap src, float px, float py, float strength, float angle, int iterations, boolean outward) {
        int w=src.getWidth(), h=src.getHeight(), n=Math.max(24,Math.min(120,iterations));
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); Canvas c=new Canvas(out);
        Rect dst=new Rect(0,0,w,h); float cx=px*w, cy=py*h;
        for(int i=0;i<n;i++) {
            float t=i/(float)(n-1); c.save(); c.rotate(angle*t,cx,cy);
            c.drawBitmap(src,crop(w,h,px,py,zoomScale(i,n,strength,outward)),dst,paint(Math.max(1,Math.round(255f/(i+1)))));
            c.restore();
        }
        return out;
    }
    private static Bitmap spin(Bitmap src, float px, float py, float angle, int iterations, boolean clockwise) {
        int w=src.getWidth(),h=src.getHeight(),n=Math.max(4,Math.min(120,iterations));
        float cx=px*w,cy=py*h,dir=clockwise?1f:-1f;
        float fit=spinFit(w,h,px,py,angle*dir);
        Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888); Canvas c=new Canvas(out);
        for(int i=0;i<n;i++) {
            float degrees=angle*(i/(float)(n-1))*dir; c.save(); c.rotate(degrees,cx,cy); c.scale(fit,fit,cx,cy);
            c.drawBitmap(src,0,0,paint(Math.max(1,Math.round(255f/(i+1))))); c.restore();
        }
        Paint highlight=new Paint(Paint.ANTI_ALIAS_FLAG); highlight.setAlpha(26); highlight.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN)); c.drawBitmap(src,0,0,highlight);
        return out;
    }
    private static float spinFit(int w,int h,float px,float py,float angle) {
        float cx=px*w,cy=py*h; double rad=Math.toRadians(angle);
        int samples=Math.max(12,(int)Math.ceil(Math.abs(rad)*180.0/Math.PI/2.0));
        float[][] corners={{0,0},{w,0},{0,h},{w,h}}; float req=1f;
        for(int s=0;s<=samples;s++) { double a=rad*s/samples, co=Math.cos(a), si=Math.sin(a);
            for(float[] q:corners) { double dx=q[0]-cx,dy=q[1]-cy,rx=dx*co-dy*si,ry=dx*si+dy*co;
                if(rx>0) req=Math.min(req,(w-cx)/(float)rx); else if(rx<0) req=Math.min(req,cx/(float)-rx);
                if(ry>0) req=Math.min(req,(h-cy)/(float)ry); else if(ry<0) req=Math.min(req,cy/(float)-ry);
            }
        } return Math.min(1f,req*1.015f);
    }

    private void saveResult() {
        if(result==null) { Toast.makeText(this,"Apply an effect first",Toast.LENGTH_SHORT).show(); return; }
        try {
            ContentValues values=new ContentValues(); values.put(MediaStore.Images.Media.DISPLAY_NAME,"ofxcam_"+System.currentTimeMillis()+".jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg"); values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/ofxcam/Processed");
            if(Build.VERSION.SDK_INT>=29) values.put(MediaStore.Images.Media.IS_PENDING,1);
            Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);
            if(uri==null) throw new IllegalStateException("MediaStore insert failed");
            try(OutputStream out=getContentResolver().openOutputStream(uri)) { if(out==null || !result.compress(Bitmap.CompressFormat.JPEG,95,out)) throw new IllegalStateException("JPEG encode failed"); }
            if(Build.VERSION.SDK_INT>=29) { ContentValues done=new ContentValues(); done.put(MediaStore.Images.Media.IS_PENDING,0); getContentResolver().update(uri,done,null,null); }
            Toast.makeText(this,"Saved to Pictures/ofxcam/Processed",Toast.LENGTH_LONG).show();
        } catch(Exception e) { Toast.makeText(this,"Save failed: "+e.getMessage(),Toast.LENGTH_LONG).show(); }
    }

    private static class EffectImageView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private Bitmap bitmap; private float px=.5f,py=.5f; private float scale=1,ox=0,oy=0;
        private CentreListener listener;
        interface CentreListener { void changed(float x,float y); }
        EffectImageView(Activity c) { super(c); setLayerType(View.LAYER_TYPE_SOFTWARE,null); }
        void setOnCentreChanged(CentreListener l) { listener=l; }
        void setImage(Bitmap b,float x,float y) { bitmap=b; px=x; py=y; invalidate(); }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c); if(bitmap==null)return;
            float bw=bitmap.getWidth(),bh=bitmap.getHeight(); scale=Math.min(getWidth()/bw,getHeight()/bh);
            float dw=bw*scale,dh=bh*scale; ox=(getWidth()-dw)/2; oy=(getHeight()-dh)/2;
            c.drawBitmap(bitmap,null,new RectF(ox,oy,ox+dw,oy+dh),p);
            float x=ox+px*dw,y=oy+py*dh; p.setColor(0xff91d5c3); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(3);
            c.drawCircle(x,y,dp(getContext(),18),p); c.drawLine(x-dp(getContext(),26),y,x+dp(getContext(),26),y,p); c.drawLine(x,y-dp(getContext(),26),x,y+dp(getContext(),26),p);
            p.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(bitmap==null)return false;
            if(e.getAction()==MotionEvent.ACTION_DOWN || e.getAction()==MotionEvent.ACTION_MOVE) {
                float dw=bitmap.getWidth()*scale,dh=bitmap.getHeight()*scale;
                px=Math.max(0.05f,Math.min(.95f,(e.getX()-ox)/dw)); py=Math.max(.05f,Math.min(.95f,(e.getY()-oy)/dh));
                if(listener!=null)listener.changed(px,py); invalidate(); return true;
            } return true;
        }
        private static int dp(android.content.Context a,float v){return (int)(v*a.getResources().getDisplayMetrics().density+.5f);}
    }
}
