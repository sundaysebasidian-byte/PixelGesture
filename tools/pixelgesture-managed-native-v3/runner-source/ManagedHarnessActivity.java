package io.pixelgesture.qa.managed.harness;
import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;
/** Synthetic neutral fixture only; never product code. */
public final class ManagedHarnessActivity extends Activity {
    @Override public void onCreate(Bundle b){super.onCreate(b);TextView v=new TextView(this);v.setText("PixelGesture isolated native QA fixture");setContentView(v);}
}
