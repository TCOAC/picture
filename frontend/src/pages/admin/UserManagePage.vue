<script setup lang="ts">
import { message } from 'ant-design-vue'
import {
  addUserUsingPost as addUser,
  updateUserUsingPost as updateUser,
} from '@/api/userController'
import { useLoginUserStore } from '@/store/loginUser'
import dayjs from 'dayjs'
import { deleteUserUsingPost, listUserVoByPageUsingPost } from '@api/userController'
import { computed, onMounted, reactive, ref } from 'vue'

// 表格列配置。
const session = useLoginUserStore()
const editing = ref<API.UserVO>()
const open = ref(false)
const saving = ref(false)
const blank = () => ({
  userAccount: '',
  userName: '',
  userProfile: '',
  userRole: 'user',
  userPassword: '',
})
const form = reactive(blank())
const own = (row: API.UserVO) => String(row.id) === String(session.loginUser.id)
function showForm(user?: API.UserVO) {
  editing.value = user
  Object.assign(form, blank())
  if (user) {
    form.userAccount = user.userAccount || ''
    form.userName = user.userName || ''
    form.userProfile = user.userProfile || ''
    form.userRole = user.userRole || 'user'
  }
  open.value = true
}
function closeForm() {
  open.value = false
  form.userPassword = ''
}
async function saveUser() {
  if (saving.value) return
  const account = form.userAccount.trim()
  if (
    !editing.value &&
    (!/^[A-Za-z0-9_]{4,32}$/.test(account) ||
      form.userPassword.length < 12 ||
      form.userPassword.length > 72)
  ) {
    message.warning('账号需为 4–32 位字母、数字或下划线，初始密码需为 12–72 位')
    return
  }
  const values = {
    userName: form.userName.trim() || account,
    userProfile: form.userProfile.trim(),
    userRole: form.userRole,
  }
  saving.value = true
  try {
    const res = editing.value
      ? await updateUser({ ...values, id: editing.value.id })
      : await addUser({ ...values, userAccount: account, userPassword: form.userPassword })
    if (res.data.code !== 0 || !res.data.data) {
      message.error(res.data.message || '保存失败')
      return
    }
    message.success(editing.value ? '用户信息已更新' : '用户已创建')
    if (!editing.value) {
      searchParams.userAccount = account
      searchParams.userName = undefined
    }
    closeForm()
    doSearch()
  } catch {
    message.error('保存失败，请检查网络连接')
  } finally {
    saving.value = false
  }
}
const columns = [
  { title: 'id', dataIndex: 'id' },
  { title: '账号', dataIndex: 'userAccount' },
  { title: '用户名', dataIndex: 'userName' },
  { title: '头像', dataIndex: 'userAvatar' },
  { title: '简介', dataIndex: 'userProfile' },
  { title: '用户角色', dataIndex: 'userRole' },
  { title: '创建时间', dataIndex: 'createTime' },
  { title: '更新时间', dataIndex: 'updateTime' },
  { title: '操作', key: 'action' },
]

// 表格数据。
const dataList = ref<API.UserVO[]>([])
// 存储数据的总数
const total = ref(0)

// 搜索条件
// 定义搜索参数对象
const searchParams = reactive<API.UserQueryRequest>({
  current: 1,
  pageSize: 10,
})

// 分页参数
// 需要动态计算，所以要使用 computed
const pagination = computed(() => {
  return {
    current: searchParams.current ?? 1,
    pageSize: searchParams.pageSize ?? 10,
    total: total.value,
    showSizeChanger: true,
    showTotal: (total: number) => `共 ${total} 条`,
  }
})

// 获取表格数据。
const fetchData = async () => {
  const res = await listUserVoByPageUsingPost({
    ...searchParams,
  })
  if (res.data.data) {
    dataList.value = res.data.data.records ?? []
    total.value = Number(res.data.data.total ?? 0)
  } else {
    message.error('获取数据失败，' + res.data.message)
  }
}

/**
 * 表格变化时触发
 * @param page
 */
const doTableChange = (page: any) => {
  searchParams.current = page.current
  searchParams.pageSize = page.pageSize
  fetchData()
}

// 获取数据
const doSearch = () => {
  // 重置页码
  searchParams.current = 1
  fetchData()
}

// 删除数据
const doDelete = async (id?: number) => {
  if (!id) {
    return
  }
  const res = await deleteUserUsingPost({ id })
  if (res.data.code === 0) {
    message.success('删除成功')
    if (dataList.value.length === 1 && (searchParams.current ?? 1) > 1)
      searchParams.current = (searchParams.current ?? 1) - 1
    // 刷新数据
    fetchData()
  } else {
    message.error('删除失败')
  }
}

// 页面加载时请求一次
onMounted(() => {
  fetchData()
})
</script>

<template>
  <a-card title="用户管理">
    <a-form layout="inline" :model="searchParams" @finish="doSearch" style="margin-bottom: 16px">
      <a-form-item label="账号">
        <a-input v-model:value="searchParams.userAccount" placeholder="输入账号" />
      </a-form-item>
      <a-form-item label="用户名">
        <a-input v-model:value="searchParams.userName" placeholder="输入用户名" />
      </a-form-item>
      <a-form-item>
        <a-button type="primary" html-type="submit">搜索</a-button>
      </a-form-item>
      <a-form-item><a-button @click="showForm()">新增用户</a-button></a-form-item>
    </a-form>
    <a-modal
      :open="open"
      :title="editing ? '编辑用户' : '新增用户'"
      ok-text="保存"
      cancel-text="取消"
      :confirm-loading="saving"
      :mask-closable="false"
      :closable="!saving"
      :cancel-button-props="{ disabled: saving }"
      @cancel="closeForm"
      @ok="saveUser"
      destroy-on-close
    >
      <a-form layout="vertical" :model="form">
        <a-form-item label="账号" required
          ><a-input
            v-model:value="form.userAccount"
            :maxlength="32"
            :disabled="!!editing"
            autocomplete="off"
            placeholder="4–32 位字母、数字或下划线"
        /></a-form-item>
        <a-form-item v-if="!editing" label="初始密码" required
          ><a-input-password
            v-model:value="form.userPassword"
            :maxlength="72"
            autocomplete="new-password"
            placeholder="12–72 位初始密码"
        /></a-form-item>
        <a-form-item label="用户名"
          ><a-input v-model:value="form.userName" :maxlength="64" placeholder="填写显示名称"
        /></a-form-item>
        <a-form-item label="简介"
          ><a-textarea v-model:value="form.userProfile" :maxlength="256" placeholder="个人简介"
        /></a-form-item>
        <a-form-item label="用户角色"
          ><a-radio-group v-model:value="form.userRole" :disabled="!!editing && own(editing)">
            <a-radio value="user">普通用户</a-radio><a-radio value="admin">管理员</a-radio>
          </a-radio-group></a-form-item
        >
      </a-form>
    </a-modal>
    <a-table
      row-key="id"
      :scroll="{ x: 1100 }"
      :columns="columns"
      :data-source="dataList"
      :pagination="pagination"
      @change="doTableChange"
    >
      <!-- 自定义列的展示效果 -->
      <template #bodyCell="{ column, record }">
        <!-- 如果有图片，显示图片 -->
        <template v-if="column.dataIndex === 'userAvatar'">
          <a-avatar :src="record.userAvatar">{{
            (record.userName || record.userAccount || '用').slice(0, 1)
          }}</a-avatar>
        </template>
        <!-- 用户角色，显示标签 -->
        <template v-else-if="column.dataIndex === 'userRole'">
          <div v-if="record.userRole === 'admin'">
            <a-tag color="green">管理员</a-tag>
          </div>
          <div v-else>
            <a-tag color="blue">普通用户</a-tag>
          </div>
        </template>
        <!-- 使用 dayjs 格式化时间 -->
        <template v-else-if="column.dataIndex === 'createTime'">
          {{ dayjs(record.createTime).format('YYYY-MM-DD HH:mm:ss') }}
        </template>
        <!-- 操作 -->
        <template v-else-if="column.key === 'action'">
          <a-space>
            <a-button size="small" @click="showForm(record)">编辑</a-button>
            <a-popconfirm
              :title="'确认删除账号 ' + record.userAccount + '？'"
              :disabled="own(record)"
              ok-text="确认删除"
              cancel-text="取消"
              @confirm="doDelete(record.id)"
            >
              <a-button size="small" danger :disabled="own(record)">删除</a-button>
            </a-popconfirm>
          </a-space>
        </template>
      </template>
    </a-table>
  </a-card>
</template>

<style scoped></style>
