package de.kalle.silentcore;
import android.os.ParcelFileDescriptor;
interface IVolumeService {
    void destroy() = 16777114;
    ParcelFileDescriptor[] prepareRestore(String apk) = 3;
    boolean master(int mode) = 2;
    String volume(int stream, int value) = 1;
}
