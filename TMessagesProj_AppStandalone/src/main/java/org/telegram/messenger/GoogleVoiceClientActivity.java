
/*
 * This is the source code of Yas Messenger for Android.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 */

package com.yas.messenger;

import com.google.android.search.verification.client.SearchActionVerificationClientActivity;
import com.google.android.search.verification.client.SearchActionVerificationClientService;

public class GoogleVoiceClientActivity extends SearchActionVerificationClientActivity {

    @Override
    public Class<? extends SearchActionVerificationClientService> getServiceClass() {
        return GoogleVoiceClientService.class;
    }
}
