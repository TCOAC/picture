/**
 * 接口模块汇总导出。
 * 本文件由 `npm run openapi`（@umijs/openapi）根据后端文档自动生成，重新生成会覆盖注释。
 * 聚合了文件、健康检查、用户三类控制器的方法，其他手写接口见 api/gallery.ts。
 */
// @ts-ignore
/* eslint-disable */
// API 更新时间：
// API 唯一标识：
import * as fileController from './fileController'
import * as mainController from './mainController'
import * as userController from './userController'
export default {
  fileController,
  mainController,
  userController,
}
