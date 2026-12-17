package de.mm20.launcher2.comms.recording;

import android.os.ParcelFileDescriptor;

interface IAudioCaptureService {
    int getUid() = 1;
    ParcelFileDescriptor startCapture(int audioSource, int sampleRate) = 2;
    void stopCapture() = 3;
    String getLastError() = 4;
    void destroy() = 16777114;
}
