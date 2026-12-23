package vn.dormant.app.shizuku;

interface IShizukuForceStopService {
    void destroy() = 16777114;
    int forceStopPackage(String packageName) = 1;
    int forceStopBatch(String newlineSeparatedPackages) = 2;
    int getPrivilegedUid() = 3;
}
