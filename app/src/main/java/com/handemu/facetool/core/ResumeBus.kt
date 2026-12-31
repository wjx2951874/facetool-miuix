package com.handemu.facetool.core

/** Activity 回到前台的回调总线：用来在授权页面返回后刷新权限状态（比加 lifecycle-compose 依赖更轻）。 */
object ResumeBus {
    var onResume: (() -> Unit)? = null
}
