/**
 * 图库模块的手写接口封装与类型定义（非自动生成）。
 * 统一封装 /api 下的图片、空间、成员相关请求，并提供图片 URL 拼装、文件大小格式化、
 * 审核状态文案等公共工具，供各个页面组件复用。
 */
import request from '@/request'
// 后端主键类型：可能以字符串形式返回，避免大整数精度丢失
export type Id = string | number
// 图片视图对象（列表、详情页面使用）
export interface Picture {
  id: Id; url: string; name: string; introduction?: string; category?: string; tags: string[];
  picWidth: number; picHeight: number; picSize: string; picFormat: string; picColor?: string;
  spaceId?: Id; userId: Id; user?: API.UserVO; reviewStatus: number; reviewMessage?: string;
  viewCount?: string; downloadCount?: string; createTime?: string;
}
export interface Space { id: Id; spaceName: string; spaceType: number; spaceLevel: number; userId: Id; maxSize: string; maxCount: string; totalSize: string; totalCount: string; role?: string }
export interface Member { id: Id; userId: Id; spaceRole: string; userName?: string; userAvatar?: string }
export interface ExternalImageSearchResult { thumbUrl?: string; fromUrl?: string; title?: string }
export interface Page<T> { records: T[]; total: string; current: string }
export async function api<T>(path: string, data?: unknown, method = 'POST'): Promise<T> {
  const res = await request<{ code: number; data: T; message: string }>('/api' + path, method === 'GET' ? { method, params: data } : { method, data })
  if (res.data.code !== 0) throw new Error(res.data.message || '操作失败')
  return res.data.data
}
export function media(p: Picture, thumbnail = false, code?: string, download = false) {
  const url = new URL(p.url, request.defaults.baseURL || location.origin)
  if (thumbnail && url.pathname.startsWith('/api/media/')) url.searchParams.set('thumbnail', 'true')
  if (code) url.searchParams.set('code', code)
  if (download) url.searchParams.set('download', 'true')
  return url.toString()
}
export function size(value: string | number) { const n = Number(value); return n < 1024 * 1024 ? `${(n / 1024).toFixed(1)} KB` : `${(n / 1024 / 1024).toFixed(1)} MB` }
export const status = ['待审核', '已通过', '已驳回']

export function searchByColor(picColor: string, spaceId?: Id) {
  return api<Picture[]>('/picture/search/color', { picColor, spaceId })
}

export function searchByPicture(pictureId: Id, spaceId?: Id) {
  return api<{ records: Picture[]; searched: number; total: number }>('/picture/search/picture', { pictureId, spaceId })
}

export function searchExternalByPicture(pictureId: Id) {
  return api<ExternalImageSearchResult[]>('/picture/search/external', { pictureId })
}
