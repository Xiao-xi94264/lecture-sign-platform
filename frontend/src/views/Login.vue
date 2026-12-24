<template>
  <div class="login-page">
    <!-- 左栏：品牌与系统说明。登录页是唯一没有侧栏的页面，
         一块纯色背景比"居中的一张白卡"更能撑住第一印象 -->
    <aside class="intro">
      <div class="intro-brand">
        <span class="intro-mark">LSP</span>
        <span class="intro-name">讲座签到与反馈平台</span>
      </div>

      <div class="intro-main">
        <h1 class="intro-title">一场讲座，<br />从报名到反馈只走一条线。</h1>
        <p class="intro-desc">
          学生报名选座、主办方现场核销、管理员看全站数据，三端共用同一套报名状态机，
          任何一步都不会丢记录。
        </p>
        <ul class="intro-points">
          <li><b>选座</b>教室分区与实景座位图，报名时直接占座</li>
          <li><b>核销</b>按报名记录批量签到，取消后候补自动补位</li>
          <li><b>反馈</b>签到后才能评价，评分与文字分开统计</li>
        </ul>
      </div>

      <div class="intro-foot">贵州大学 软件工程 2402 · G12 课程设计</div>
    </aside>

    <!-- 右栏：登录表单 -->
    <main class="panel-side">
      <div class="login-card">
        <div class="form-head">
          <h2 class="form-title">登录</h2>
          <p class="form-sub">学生用学号，教师用用户名</p>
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
          <span class="divider">·</span>
          <el-link type="info" :underline="false" @click="openForgot">忘记密码</el-link>
        </div>

        <div class="hint">
          <p class="hint-title">演示账号（密码 LSP@2026）</p>
          <p>管理员 admin ｜ 主办方 teacher01 ｜ 学生 stu2024001</p>
        </div>
      </div>
    </main>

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
/* 登录页是左右分栏：左侧说明系统是什么，右侧只管登录。
   上一版是"居中一张白卡 + 蓝色渐变底"，那是模板感最重的写法。 */
.login-page {
  display: grid;
  grid-template-columns: minmax(360px, 42%) 1fr;
  height: 100vh;
  background: #f8f8f5;
  overflow: hidden;
}

.intro {
  position: relative;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  gap: 32px;
  padding: 40px clamp(26px, 3.2vw, 52px) 34px;
  /* 背景是一张讲座现场图：讲台、投影、前排听众的背影都在暗部里，
     只给"这是讲座平台"的氛围，不去和文字抢 */
  background: #1a2129 url('../assets/login-lecture.jpg') center 42% / cover no-repeat;
  color: #a9b4bd;
  overflow: hidden;
}

/* 压暗遮罩。两层叠加：一层从左往右减（文字在左侧，左暗右亮），
   一层从上往下先压后放再压（上放标题、中放照片、下压课程署名）。
   照片亮部（投影屏幕、讲台灯）约保留一半亮度，看得到"这是讲座"；
   文字底下再叠 0.55 以上的暗，白色标题不用 text-shadow 也读得清 */
.intro::after {
  content: '';
  position: absolute;
  inset: 0;
  background:
    linear-gradient(90deg, rgba(16, 22, 20, 0.74) 0%, rgba(16, 22, 20, 0.44) 46%, rgba(16, 22, 20, 0.28) 100%),
    linear-gradient(
      180deg,
      rgba(16, 22, 20, 0.84) 0%,
      rgba(16, 22, 20, 0.18) 30%,
      rgba(16, 22, 20, 0.24) 64%,
      rgba(16, 22, 20, 0.9) 100%
    );
  pointer-events: none;
}

.intro > * {
  position: relative;
  z-index: 1;
}

.intro-brand {
  display: flex;
  align-items: center;
  gap: 10px;
}

.intro-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: #2e6b5c;
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.06em;
}

.intro-name {
  font-size: 13.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
  color: #fff;
}

.intro-title {
  margin: 0 0 14px;
  font-size: clamp(22px, 2.1vw, 27px);
  line-height: 1.5;
  font-weight: 600;
  letter-spacing: -0.01em;
  color: #fff;
}

.intro-desc {
  max-width: 32em;
  margin: 0 0 24px;
  font-size: 13px;
  line-height: 1.9;
  color: #b6c2bb;
}

.intro-points {
  margin: 0;
  padding: 0;
  list-style: none;
}

.intro-points li {
  padding: 8px 0 8px 12px;
  border-left: 2px solid rgba(255, 255, 255, 0.1);
  font-size: 13px;
  line-height: 1.7;
}

.intro-points b {
  margin-right: 8px;
  font-weight: 600;
  color: #e6ece8;
}

.intro-foot {
  font-size: 12px;
  letter-spacing: 0.02em;
  color: #9aa6a0;
}

.panel-side {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 32px;
  overflow-y: auto;
}

.login-card {
  width: 100%;
  max-width: 360px;
  padding: 30px 28px 22px;
  background: #ffffff;
  border: 1px solid var(--lsp-border);
  border-radius: 10px;
}

.form-head {
  margin-bottom: 20px;
}

.form-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.01em;
  color: var(--lsp-ink);
}

.form-sub {
  margin: 6px 0 0;
  font-size: 12.5px;
  color: var(--lsp-ink-3);
}

/* 窄屏（手机、分屏半边）退化成单列，左栏整块隐藏。
   断点取 760：再窄左栏只剩 320px，说明文字会挤成竖条 */
@media (max-width: 760px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .intro {
    display: none;
  }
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
