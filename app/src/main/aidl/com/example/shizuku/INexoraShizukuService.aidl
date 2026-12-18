package com.example.shizuku;

interface INexoraShizukuService {
    void destroy();
    int getUid();
    String execCommand(String command);
}
