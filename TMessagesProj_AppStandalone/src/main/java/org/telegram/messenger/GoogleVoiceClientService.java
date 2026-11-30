
/*
 * This is the source code of Yas Messenger for Android.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 */

package com.yas.messenger;

import android.content.Intent;
import android.os.Bundle;

import com.google.android.search.verification.client.SearchActionVerificationClientService;

public class GoogleVoiceClientService extends SearchActionVerificationClientService {

    @Override
    public void performAction(Intent intent, boolean isVerified, Bundle options) {
        AndroidUtilities.googleVoiceClientService_performAction(intent, isVerified, options);
    }
}
