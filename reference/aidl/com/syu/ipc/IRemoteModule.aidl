// Descriptor must be exactly "com.syu.ipc.IRemoteModule". Method order fixes the transaction codes (1..4).
package com.syu.ipc;
import com.syu.ipc.IModuleCallback;
import com.syu.ipc.ModuleObject;
interface IRemoteModule {
    oneway void cmd(int code, in int[] ints, in float[] flts, in String[] strs);   // txn 1
    ModuleObject get(int code, in int[] ints, in float[] flts, in String[] strs);  // txn 2 (null on sound module for C32107)
    oneway void register(IModuleCallback cb, int updateCode, int update);          // txn 3, update=1 pushes current value
    oneway void unregister(IModuleCallback cb, int updateCode);                    // txn 4
}
