package com.justningjx.ningassistant;

import android.app.Activity;
import android.content.Intent;
import android.graphics.ImageFormat;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.List;

/** v0.7.28 扫一扫加好友：相机预览+ZXing 解码（Apache-2.0），卓易通可用老 Camera API。 */
public class ScanActivity extends Activity implements SurfaceHolder.Callback, Camera.PreviewCallback {
    private Camera camera;
    private volatile boolean decoding=false, done=false;

    @Override protected void onCreate(Bundle b){
        super.onCreate(b);
        FrameLayout root=new FrameLayout(this);
        SurfaceView sv=new SurfaceView(this);
        sv.getHolder().addCallback(this);
        root.addView(sv,new FrameLayout.LayoutParams(-1,-1));
        TextView tip=new TextView(this);
        tip.setText("对准对方小白的二维码名片");
        tip.setTextColor(0xFFFFFFFF); tip.setTextSize(17);
        tip.setPadding(40,60,40,20);
        root.addView(tip);
        setContentView(root);
    }
    @Override public void surfaceCreated(SurfaceHolder h){
        try{
            camera=Camera.open();
            Camera.Parameters p=camera.getParameters();
            List<Camera.Size> sizes=p.getSupportedPreviewSizes();
            Camera.Size best=sizes.get(0);
            for(Camera.Size s:sizes) if(s.width<=1280&&s.width>best.width) best=s;
            p.setPreviewSize(best.width,best.height);
            p.setPreviewFormat(ImageFormat.NV21);
            List<String> focus=p.getSupportedFocusModes();
            if(focus!=null&&focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            camera.setDisplayOrientation(90);
            camera.setPreviewDisplay(h);
            camera.setPreviewCallback(this);
            camera.startPreview();
        }catch(Exception e){
            setResult(RESULT_CANCELED,new Intent().putExtra("error","相机打不开："+e.getMessage()));
            finish();
        }
    }
    @Override public void onPreviewFrame(byte[] data,Camera cam){
        if(done||decoding||data==null) return;
        decoding=true;
        final byte[] frame=data.clone();
        final Camera.Size size=cam.getParameters().getPreviewSize();
        new Thread(new Runnable(){ public void run(){
            try{
                // 预览旋转 90 度，解码时把帧转正
                byte[] rotated=new byte[frame.length];
                int w=size.width,h=size.height;
                for(int y=0;y<h;y++) for(int x=0;x<w;x++)
                    rotated[x*h+(h-1-y)]=frame[y*w+x];
                PlanarYUVLuminanceSource src=new PlanarYUVLuminanceSource(
                    rotated,h,w,0,0,h,w,false);
                String text=new QRCodeReader().decode(
                    new BinaryBitmap(new HybridBinarizer(src))).getText();
                if(text!=null&&text.startsWith("xiaobai://friend")){
                    done=true;
                    runOnUiThread(new Runnable(){ public void run(){
                        setResult(RESULT_OK,new Intent().putExtra("payload",text));
                        finish();
                    }});
                    return;
                }
            }catch(Exception ignored){}
            decoding=false;
        }}).start();
    }
    @Override public void surfaceChanged(SurfaceHolder h,int f,int w,int ht){}
    @Override public void surfaceDestroyed(SurfaceHolder h){ release(); }
    @Override protected void onPause(){ super.onPause(); release(); }
    private void release(){
        try{ if(camera!=null){ camera.setPreviewCallback(null);
            camera.stopPreview(); camera.release(); camera=null; } }catch(Exception ignored){}
    }
}
