/*
 * Copyright (C) 2019-2024 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.launcher3.lineage.trust;

import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;

import androidx.annotation.NonNull;

import com.android.launcher3.AppFilter;
import com.android.launcher3.lineage.trust.db.TrustComponent;
import com.android.launcher3.lineage.trust.db.TrustDatabaseHelper;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.util.UserIconInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class LoadTrustComponentsTask extends AsyncTask<Void, Integer, List<TrustComponent>> {
    @NonNull
    private TrustDatabaseHelper mDbHelper;

    @NonNull
    private Context mContext;

    @NonNull
    private AppFilter mAppFilter;

    @NonNull
    private Callback mCallback;

    LoadTrustComponentsTask(@NonNull TrustDatabaseHelper dbHelper,
            @NonNull Context context,
            @NonNull AppFilter appFilter,
            @NonNull Callback callback) {
        mDbHelper = dbHelper;
        mContext = context;
        mAppFilter = appFilter;
        mCallback = callback;
    }

    @Override
    protected List<TrustComponent> doInBackground(Void... voids) {
        List<TrustComponent> list = new ArrayList<>();

        // Apps of the main user plus its clone and sandbox profiles
        LauncherApps launcherApps = mContext.getSystemService(LauncherApps.class);
        UserCache userCache = UserCache.INSTANCE.get(mContext);
        List<LauncherActivityInfo> apps = new ArrayList<>();
        for (UserHandle user : userCache.getUserProfiles()) {
            UserIconInfo info = userCache.getUserInfo(user);
            if (Process.myUserHandle().equals(user) || info.isCloned() || info.isSandbox()) {
                apps.addAll(launcherApps.getActivityList(null, user));
            }
        }

        int numPackages = apps.size();
        for (int i = 0; i < numPackages; i++) {
            LauncherActivityInfo app = apps.get(i);
            if (!mAppFilter.shouldShowApp(app.getComponentName())) {
                continue;
            }

            String key = TrustDatabaseHelper.key(mContext, app.getComponentName().getPackageName(),
                    app.getUser());
            String label = app.getApplicationInfo()
                    .loadLabel(mContext.getPackageManager()).toString();
            list.add(new TrustComponent(key, app.getBadgedIcon(0), label,
                    mDbHelper.isPackageHidden(key), mDbHelper.isPackageProtected(key)));

            publishProgress(Math.round(i * 100f / numPackages));
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Collections.sort(list, (a, b) -> a.getLabel().compareTo(b.getLabel()));
        }

        return list;
    }

    @Override
    protected void onProgressUpdate(Integer... values) {
        if (values.length > 0) {
            mCallback.onLoadListProgress(values[0]);
        }
    }

    @Override
    protected void onPostExecute(List<TrustComponent> trustComponents) {
        mCallback.onLoadCompleted(trustComponents);
    }

    interface Callback {
        void onLoadListProgress(int progress);
        void onLoadCompleted(List<TrustComponent> result);
    }
}
