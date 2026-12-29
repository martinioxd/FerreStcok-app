package com.example.myapplication;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;

import static org.junit.Assert.assertNull;

public class PaymentDeepLinkRemovalTest {
    @Test
    public void paymentDeepLinksDoNotResolveToFerreStock() {
        Context context = ApplicationProvider.getApplicationContext();
        PackageManager packageManager = context.getPackageManager();
        String packageName = context.getPackageName();

        assertNull(resolve(packageManager, packageName, "ferrestock://pago-exitoso"));
        assertNull(resolve(packageManager, packageName, "ferrestock://pago-cancelado"));
    }

    private ResolveInfo resolve(PackageManager packageManager, String packageName, String uri) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(Uri.parse(uri));
        intent.setPackage(packageName);
        return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
    }
}
