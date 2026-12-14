/**
 * 路由表。
 * 使用 History 模式；每条路由的 meta.access 声明所需权限（user / admin），
 * 由 @/access 中的全局守卫统一校验；meta.hideInMenu 的路由不会出现在顶部菜单。
 * 多个路径复用同一页面组件：GalleryPage 按路径前缀区分公共图库、我的作品、空间图库与审核列表；
 * InsightsPage 同时服务于 /analysis 与 /admin/analysis。
 */
import { createRouter, createWebHistory } from 'vue-router'
import HomePage from '@/pages/HomePage.vue'
import UserLoginPage from '@/pages/user/UserLoginPage.vue'
import UserRegisterPage from '@/pages/user/UserRegisterPage.vue'
import UserManagePage from '@/pages/admin/UserManagePage.vue'
import NoAuthPage from '@/pages/NoAuthPage.vue'
import ACCESS_ENUM from '@/access/accessEnum'
import GalleryPage from '@/pages/GalleryPage.vue'
import UploadPage from '@/pages/UploadPage.vue'
import PictureDetailPage from '@/pages/PictureDetailPage.vue'
import SharePage from '@/pages/SharePage.vue'
import SpacesPage from '@/pages/SpacesPage.vue'
import AnalysisPage from '@/pages/InsightsPage.vue'
import SimilarPage from '@/pages/SimilarPage.vue'
import SpaceManagePage from '@/pages/admin/SpaceManagePage.vue'
import MembershipPage from '@/pages/MembershipPage.vue'


const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: '主页',
      // 公共图库（无需登录）
      component: GalleryPage,
    },
    // 以下 meta.access = USER 表示需要登录；ADMIN 表示需要管理员
    { path: '/upload', component: UploadPage, meta: { access: ACCESS_ENUM.USER } },
    { path: '/my', component: GalleryPage, meta: { access: ACCESS_ENUM.USER } },
    // 图片详情：无需登录，分享访问时通过 query 中的 code 鉴权
    { path: '/picture/:id', component: PictureDetailPage },
    // 分享页：凭分享码查看
    { path: '/share/:code', component: SharePage },
    { path: '/space', component: SpacesPage, meta: { access: ACCESS_ENUM.USER } },
    { path: '/space/:id', component: GalleryPage, meta: { access: ACCESS_ENUM.USER } },
    { path: '/analysis', component: AnalysisPage, meta: { access: ACCESS_ENUM.USER } },
    { path: '/membership', component: MembershipPage, meta: { access: ACCESS_ENUM.USER } },
    // 全站分析仅管理员可见
    { path: '/admin/analysis', component: AnalysisPage, meta: { access: ACCESS_ENUM.ADMIN } },
    // 相似图片：公开访问
    { path: '/similar/:id', component: SimilarPage },
    // 管理端图片审核列表
    { path: '/admin/pictures', component: GalleryPage, meta: { access: ACCESS_ENUM.ADMIN } },
    // 旧地址重定向到新的审核列表
    { path: '/admin/pictureManage', redirect: '/admin/pictures', meta: { access: ACCESS_ENUM.ADMIN } },
    { path: '/admin/spaces', component: SpaceManagePage, meta: { access: ACCESS_ENUM.ADMIN } },
    // 登录 / 注册页：公开访问
    {
      path: '/user/login',
      name: '用户登录',
      component: UserLoginPage,
    },
    {
      path: '/user/register',
      name: '用户注册',
      component: UserRegisterPage,
    },
    {
      path: '/admin/userManage',
      name: '用户管理',
      component: UserManagePage,
      meta: {
        access: ACCESS_ENUM.ADMIN,
      },
    },
    // 无权限提示页：隐藏于菜单之外
    {
      path: '/noAuth',
      name: '无权限',
      component: NoAuthPage,
      meta: {
        hideInMenu: true,
      },
    },
  ],
})

export default router
