package moe.shizuku.server;

/** Shizuku 用户服务约定接口：服务端解绑时会调 destroy()。 */
interface IUserService {
    void destroy();
}
