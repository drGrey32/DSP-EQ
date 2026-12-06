// Descriptor must be exactly "com.syu.ipc.IRemoteToolkit" (com.syu.ms ToolkitService, action com.syu.ms.toolkit).
package com.syu.ipc;
import com.syu.ipc.IRemoteModule;
interface IRemoteToolkit {
    IRemoteModule getRemoteModule(int moduleCode); // txn 1
}
