/**
 * 权限定义。
 * 三个取值同时用于：用户的 userRole 字段、路由 meta.access、菜单过滤。
 */
const ACCESS_ENUM = {
  // 未登录
  NOT_LOGIN: 'notLogin',
  // 普通用户（已登录）
  USER: 'user',
  // 管理员
  ADMIN: 'admin',
}

export default ACCESS_ENUM
