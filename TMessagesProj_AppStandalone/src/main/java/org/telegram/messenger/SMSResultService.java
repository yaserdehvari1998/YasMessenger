
package com.yas.messenger;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class YasSMSResultService extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        YasSMSJobController.receivedSMSIntent(intent, getResultCode());
    }
}
