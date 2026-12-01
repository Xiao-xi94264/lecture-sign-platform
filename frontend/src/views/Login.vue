<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <div class="brand-mark">LSP</div>
        <h1 class="brand-title">讲座签到与反馈平台</h1>
        <p class="brand-sub">LectureSignPlatform</p>
      </div>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="large"
        @keyup.enter="onSubmit"
      >
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" placeholder="请输入用户名" :prefix-icon="User" clearable />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="请输入密码"
            :prefix-icon="Lock"
            show-password
          />
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="onSubmit">
          登 录
        </el-button>
      </el-form>

      <div class="hint">
        <p class="hint-title">演示账号（密码 LSP@2026）</p>
        <p>管理员 admin ｜ 主办方 teacher01 ｜ 学生 stu2024001</p>
      </div>
    </div>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'

/**
 * 登录页。登录接口由 zjx 在 auth 域实现：
 * POST /api/auth/login  →  Result&lt;{ token, userInfo: { id, username, realName, roleCode, roleName } }&gt;
 *
 * 在接口实现之前，点登录会提示"接口不存在，后端可能还没实现"，这是预期行为。
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const formRef = ref()
const loading = ref(false)

const form = reactive({
  username: '',
  password: ''
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, message: '密码至少 6 位', trigger: 'blur' }
  ]
}

async function onSubmit() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    await userStore.login({ ...form })
    ElMessage.success('登录成功')
    const redirect = route.query.redirect
    router.replace(typeof redirect === 'string' && redirect ? redirect : '/home')
  } catch {
    // 错误提示已由 axios 拦截器统一弹出，这里不重复提示
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100vh;
  background: linear-gradient(180deg, #f5f7fa 0%, #eef2f7 100%);
}

.login-card {
  width: 380px;
  padding: 32px;
  background: #ffffff;
  border-radius: 12px;
  border: 1px solid var(--el-border-color-lighter);
}

.brand {
  text-align: center;
  margin-bottom: 24px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 10px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 14px;
  font-weight: 500;
  margin-bottom: 12px;
}

.brand-title {
  margin: 0;
  font-size: 18px;
  font-weight: 500;
}

.brand-sub {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.submit {
  width: 100%;
  margin-top: 8px;
}

.hint {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px dashed var(--el-border-color-lighter);
  font-size: 12px;
  color: var(--el-text-color-secondary);
  text-align: center;
  line-height: 1.7;
}

.hint-title {
  margin: 0 0 4px;
  font-weight: 500;
}

.hint p {
  margin: 0;
}
</style>
