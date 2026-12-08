package com.rootterm.launcher;

interface IShizukuShellService {
    String exec(String command);
    int getUid();
    void destroy();
}
