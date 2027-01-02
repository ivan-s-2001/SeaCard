package ru.merrcurys.seacard.wear;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.*;
import android.text.TextUtils;
import com.google.android.gms.wearable.*;
import com.google.zxing.common.BitMatrix;
import ru.merrcurys.seacard.watchcommon.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Offline checkout: list of selected cards, then unscaled high contrast code. */
public class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final int BG=0xFF121319, PANEL=0xFF202129, INK=0xFFF7F7FA, MUTED=0xFFB3B4C1;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private WatchCard shown;
    private long revision=0;
    private int generation=0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        showList();
    }
    @Override protected void onResume() {
        super.onResume();
        WatchStore.prefs(this).registerOnSharedPreferenceChangeListener(this);
        if(shown==null) showList();
        Wearable.getDataClient(this).getDataItems().addOnSuccessListener(items->{
            try {
                for(DataItem item:items) if(WatchPayload.PATH.equals(item.getUri().getPath())) SyncListener.receive(this,item);
            }finally{items.release();}
        });
    }
    @Override protected void onPause() {
        WatchStore.prefs(this).unregisterOnSharedPreferenceChangeListener(this);
        restoreScreen();
        // Do not display an old code when waking after update.
        shown=null;generation++;
        super.onPause();
    }
    @Override protected void onDestroy() { worker.shutdownNow();super.onDestroy(); }
    @Override public void onSharedPreferenceChanged(SharedPreferences p,String key) {
        runOnUiThread(this::showList);
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private TextView label(String value,int sp,int color) {
        TextView t=new TextView(this); t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setGravity(Gravity.CENTER);return t;
    }
    private void restoreScreen() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams params=getWindow().getAttributes();params.screenBrightness=-1f;getWindow().setAttributes(params);
    }
    private void showList() {
        if(isFinishing()||isDestroyed())return;
        shown=null;generation++;restoreScreen();
        WatchPayload snapshot=WatchStore.read(this);
        revision=snapshot==null?0:snapshot.version;
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(BG);
        LinearLayout list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);
        int safe=getResources().getConfiguration().isScreenRound()?dp(24):dp(10);
        list.setPadding(safe,dp(22),safe,dp(24));list.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER);
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.kartenok);
        header.addView(mark, new LinearLayout.LayoutParams(dp(26), dp(26)));
        TextView title = label(getString(R.string.app_name), 18, INK);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(6), 0, 0, 0);
        header.addView(title, new LinearLayout.LayoutParams(-2, -2));
        list.addView(header, new LinearLayout.LayoutParams(-1, -2));
        if(snapshot==null||snapshot.cards.isEmpty()) {
            TextView empty=label("Выберите карты на телефоне и отправьте их на часы",15,MUTED);
            empty.setPadding(dp(6),dp(10),dp(6),dp(10));list.addView(empty,new LinearLayout.LayoutParams(-1,-2));
        }else for(WatchCard c:snapshot.cards) {
            Button button=new Button(this);button.setAllCaps(false);button.setText(c.name);button.setTextSize(15);button.setTextColor(INK);button.setMinHeight(dp(52));
            GradientDrawable tile=new GradientDrawable();tile.setColor(PANEL);tile.setCornerRadius(dp(14));
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22A8BBFF),tile,null));
            button.setMaxLines(2);button.setEllipsize(TextUtils.TruncateAt.END);
            button.setOnClickListener(v->showCard(c));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(6);list.addView(button,p);
        }
        scroll.addView(list);setContentView(scroll);
    }
    private void showCard(WatchCard card) {
        shown=card;final int serial=++generation;
        final long rev=revision;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p=getWindow().getAttributes();p.screenBrightness=1f;getWindow().setAttributes(p);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        ProgressBar progress=new ProgressBar(this);root.addView(progress,new FrameLayout.LayoutParams(dp(35),dp(35),Gravity.CENTER));
        setContentView(root);
        root.post(()->{
            int screen=Math.min(root.getWidth(),root.getHeight());
            int side=(int)(screen*(getResources().getConfiguration().isScreenRound()?0.68f:0.9f));
            worker.submit(()->{
                Bitmap bitmap=null;
                try {
                    BitMatrix matrix=WatchBarcode.render(card,side);
                    int w=matrix.getWidth(),h=matrix.getHeight();int[] px=new int[w*h];
                    for(int y=0;y<h;y++)for(int x=0;x<w;x++)px[y*w+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
                    bitmap=Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888);
                }catch(Exception ignored){}
                final Bitmap result=bitmap;
                runOnUiThread(()->{
                    if(isFinishing()||isDestroyed()||generation!=serial||revision!=rev||shown!=card) {
                        if(result!=null)result.recycle();return;
                    }
                    root.removeAllViews();
                    if(result==null) {
                        TextView unavailable=label("Код слишком плотный. Покажите его на телефоне.",14,Color.WHITE);
                        unavailable.setPadding(dp(24),dp(8),dp(24),dp(8));root.addView(unavailable,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
                    } else {
                        result.setDensity(getResources().getDisplayMetrics().densityDpi);
                        ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER);
                        BitmapDrawable drawable=new BitmapDrawable(getResources(),result);drawable.setFilterBitmap(false);
                        image.setImageDrawable(drawable);image.setContentDescription("Код карты "+card.name);
                        root.addView(image,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
                    }
                    root.setOnClickListener(v->showList());
                });
            });
        });
    }
    @Override public void onBackPressed(){if(shown!=null)showList();else super.onBackPressed();}
}
