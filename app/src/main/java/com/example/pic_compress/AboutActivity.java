package com.example.pic_compress;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

public class AboutActivity extends AppCompatActivity {
    private static final String TAG = "AboutActivity";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_about);

        // 设置工具栏
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowHomeEnabled(true);

        // 设置版本号
        TextView versionTextView = findViewById(R.id.versionTextView);
        versionTextView.setText(getString(R.string.app_version));

        // 设置作者信息点击事件
        TextView authorNameTextView = findViewById(R.id.authorNameTextView);
        authorNameTextView.setOnClickListener(v -> {
            // 可以跳转到作者主页或其他链接
            Toast.makeText(this, "点击了作者名称", Toast.LENGTH_SHORT).show();
        });

        // 设置邮箱点击事件
        TextView emailTextView = findViewById(R.id.emailTextView);
        emailTextView.setOnClickListener(v -> {
            Intent emailIntent = new Intent(Intent.ACTION_SENDTO);
            emailIntent.setData(Uri.parse("mailto:1399447550@qq.com"));
            try {
                startActivity(emailIntent);
            } catch (Exception e) {
                Log.e(TAG, "发送邮件失败: " + e.getMessage());
                Toast.makeText(this, "无法打开邮件应用", Toast.LENGTH_SHORT).show();
            }
        });

        // 设置公众号点击事件
        TextView wechatTextView = findViewById(R.id.wechatTextView);
        wechatTextView.setOnClickListener(v -> {
            // 弹出提示信息
            Toast.makeText(this, "此为作者微信，女生直达，男生邮箱联系", Toast.LENGTH_LONG).show();
        });

        // 设置检查更新按钮点击事件
        TextView checkUpdateTextView = findViewById(R.id.checkUpdateTextView);
        checkUpdateTextView.setOnClickListener(v -> {
            checkForUpdates();
        });
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    /**
     * 检查更新功能
     */
    private void checkForUpdates() {
        // 这里可以实现实际的版本检查逻辑
        // 例如访问服务器API获取最新版本信息
        Toast.makeText(this, "当前已是最新版本", Toast.LENGTH_SHORT).show();
    }
}
