package dev.pixelshade.shizuku;

interface IShellService {
    void destroy() = 16777114;
    String exec(String cmd) = 1;
    boolean setNfcEnabled(boolean enabled) = 2;
}
