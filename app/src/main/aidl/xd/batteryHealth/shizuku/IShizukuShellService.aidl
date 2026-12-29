package xd.batteryHealth.shizuku;

import android.os.ParcelFileDescriptor;

interface IShizukuShellService {
    void destroy() = 16777114;
    String grantAppPermissions(String packageName) = 1;
    void dumpBatterystatsToFd(in ParcelFileDescriptor outFd) = 2;
}
