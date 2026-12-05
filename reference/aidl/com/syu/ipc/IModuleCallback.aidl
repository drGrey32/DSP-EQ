// Descriptor must be exactly "com.syu.ipc.IModuleCallback".
package com.syu.ipc;
oneway interface IModuleCallback {
    void update(int updateCode, in int[] ints, in float[] flts, in String[] strs); // txn 1
}
