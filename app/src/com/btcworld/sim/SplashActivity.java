package com.btcworld.sim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;

/** 开屏：仅在此处弹出一次免责声明，进入主界面后不再重复提醒 */
public class SplashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        new AlertDialog.Builder(this, R.style.DarkDialog)
                .setTitle(R.string.disclaimer_title)
                .setMessage(R.string.disclaimer_msg)
                .setCancelable(false)
                .setPositiveButton(R.string.disclaimer_ok, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        go();
                    }
                })
                .show();
    }

    private void go() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
