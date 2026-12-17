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
        <el-form-item label="学号 / 用户名" prop="username">
          <el-input
            v-model="form.username"
            placeholder="学生填学号，老师填用户名"
            :prefix-icon="User"
            clearable
          />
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

      <div class="links">
        <el-link type="primary" :underline="false" @click="openRegister">注册账号</el-link>
        <span class="divider">|</span>
        <el-link type="info" :underline="false" @click="openForgot">忘记密码</el-link>
      </div>

      <div class="hint">
        <p class="hint-title">演示账号（密码 LSP@2026）</p>
        <p>管理员 admin ｜ 主办方 teacher01 ｜ 学生 stu2024001</p>
      </div>
    </div>

    <!-- 注册：学号即登录名，密码自己设 -->
    <el-dialog v-model="registerVisible" title="学生注册" width="440px" append-to-body>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="学号就是登录账号，注册后用它登录；密码由你自己设置。"
        class="dialog-tip"
      />
      <el-form ref="registerRef" :model="registerForm" :rules="registerRules" label-width="88px">
        <el-form-item label="学号" prop="studentNo">
          <el-input v-model="registerForm.studentNo" placeholder="7-20 位数字，如 2400770080" clearable />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="registerForm.realName" placeholder="真实姓名，签到核验用" clearable />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="registerForm.password" type="password" show-password placeholder="6-32 位" />
        </el-form-item>
        <el-form-item label="确认密码" prop="confirmPassword">
          <el-input v-model="registerForm.confirmPassword" type="password" show-password placeholder="再输入一次" />
        </el-form-item>
        <el-form-item label="学院">
          <el-input v-model="registerForm.college" placeholder="选填" clearable />
        </el-form-item>
        <el-form-item label="班级">
          <el-input v-model="registerForm.className" placeholder="选填，如 软工2402" clearable />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="registerLoading" @click="onRegister">注册</el-button>
      </template>
    </el-dialog>

    <!-- 忘记密码：只提交申请，由管理员重置为企业初始密码 -->
    <el-dialog v-model="forgotVisible" title="忘记密码" width="440px" append-to-body>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="提交后由管理员审核，通过后密码重置为初始密码 LSP@2026，登录后请尽快修改。"
        class="dialog-tip"
      />
      <el-form ref="forgotRef" :model="forgotForm" :rules="forgotRules" label-width="88px">
        <el-form-item label="学号" prop="studentNo">
          <el-input v-model="forgotForm.studentNo" placeholder="你注册时用的学号" clearable />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="forgotForm.realName" placeholder="与注册时一致的姓名" clearable />
        </el-form-item>
        <el-form-item label="联系方式">
          <el-input v-model="forgotForm.contact" placeholder="手机或邮箱，便于管理员核实" clearable />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="forgotForm.reason" type="textarea" :rows="2" placeholder="选填，如：密码记错了" />
        </el-form-item>
      </el-form>
      <div v-if="forgotResult" class="forgot-result">
        当前状态：<el-tag size="small" :type="forgotResult.status === 1 ? 'success' : forgotResult.status === 2 ? 'danger' : 'warning'">
          {{ forgotResult.statusName }}
        </el-tag>
        <span v-if="forgotResult.remark" class="forgot-remark">（{{ forgotResult.remark }}）</span>
      </div>
      <template #footer>
        <el-button @click="forgotVisible = false">关闭</el-button>
        <el-button :loading="queryingStatus" @click="onQueryResetStatus">查询进度</el-button>
        <el-button type="primary" :loading="forgotLoading" @click="onForgot">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { applyPasswordReset, getLatestPasswordReset, register } from '@/api/auth'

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
  username: [{ required: true, message: '请输入学号或用户名', trigger: 'blur' }],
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

/* ---------------- 注册 ---------------- */
const registerVisible = ref(false)
const registerLoading = ref(false)
const registerRef = ref()

const registerForm = reactive({
  studentNo: '',
  realName: '',
  password: '',
  confirmPassword: '',
  college: '',
  className: ''
})

const registerRules = {
  studentNo: [
    { required: true, message: '请输入学号', trigger: 'blur' },
    { pattern: /^[0-9]{7,20}$/, message: '学号须为 7-20 位数字', trigger: 'blur' }
  ],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  password: [
    { required: true, message: '请设置密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度须为 6-32 位', trigger: 'blur' }
  ],
  confirmPassword: [
    { required: true, message: '请再输入一次密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== registerForm.password) {
          callback(new Error('两次输入的密码不一致'))
          return
        }
        callback()
      },
      trigger: 'blur'
    }
  ]
}

function openRegister() {
  registerVisible.value = true
}

async function onRegister() {
  const valid = await registerRef.value?.validate().catch(() => false)
  if (!valid) return

  registerLoading.value = true
  try {
    await register({
      studentNo: registerForm.studentNo.trim(),
      realName: registerForm.realName.trim(),
      password: registerForm.password,
      college: registerForm.college.trim() || null,
      className: registerForm.className.trim() || null
    })
    ElMessage.success('注册成功，请用学号登录')
    // 注册完直接把学号填进登录框，少一次手输
    form.username = registerForm.studentNo.trim()
    registerVisible.value = false
  } catch {
    // 提示由拦截器统一给出（如"该学号已被注册"）
  } finally {
    registerLoading.value = false
  }
}

/* ---------------- 忘记密码 ---------------- */
const forgotVisible = ref(false)
const forgotLoading = ref(false)
const queryingStatus = ref(false)
const forgotRef = ref()
const forgotResult = ref(null)

const forgotForm = reactive({
  studentNo: '',
  realName: '',
  contact: '',
  reason: ''
})

const forgotRules = {
  studentNo: [
    { required: true, message: '请输入学号', trigger: 'blur' },
    { pattern: /^[0-9]{7,20}$/, message: '学号须为 7-20 位数字', trigger: 'blur' }
  ],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }]
}

function openForgot() {
  forgotVisible.value = true
  forgotResult.value = null
}

async function onForgot() {
  const valid = await forgotRef.value?.validate().catch(() => false)
  if (!valid) return

  forgotLoading.value = true
  try {
    forgotResult.value = await applyPasswordReset({
      studentNo: forgotForm.studentNo.trim(),
      realName: forgotForm.realName.trim(),
      contact: forgotForm.contact.trim() || null,
      reason: forgotForm.reason.trim() || null
    })
    ElMessage.success('申请已提交，请等待管理员审核')
  } catch {
    // 例如"已有待审核的重置申请"
  } finally {
    forgotLoading.value = false
  }
}

async function onQueryResetStatus() {
  if (!forgotForm.studentNo.trim()) {
    ElMessage.warning('请先输入学号')
    return
  }
  queryingStatus.value = true
  try {
    const data = await getLatestPasswordReset(forgotForm.studentNo.trim())
    forgotResult.value = data
    if (!data) {
      ElMessage.info('这个学号还没有提交过申请')
    }
  } catch {
    // 忽略：查询失败不阻塞提交申请
  } finally {
    queryingStatus.value = false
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

.links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 12px;
  font-size: 13px;
}

.divider {
  color: var(--el-border-color);
}

.dialog-tip {
  margin-bottom: 16px;
}

.forgot-result {
  padding: 8px 12px;
  background: var(--el-fill-color-lighter);
  border-radius: 6px;
  font-size: 13px;
}

.forgot-remark {
  color: var(--el-text-color-secondary);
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
