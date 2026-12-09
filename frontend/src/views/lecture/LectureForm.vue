<template>
  <FormDialog
    v-model="visible"
    :mode="mode"
    title="讲座"
    width="640px"
    :submitting="submitting"
    @submit="submit"
    @closed="reset"
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" :disabled="submitting">
      <el-form-item label="标题" prop="title">
        <el-input v-model="form.title" maxlength="100" show-word-limit placeholder="例如：面向大数据的分布式系统实践" />
      </el-form-item>

      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="主讲人" prop="speaker">
            <el-input v-model="form.speaker" maxlength="50" placeholder="姓名" />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="头衔" prop="speakerTitle">
            <el-input v-model="form.speakerTitle" maxlength="50" placeholder="选填，如：教授 / CTO" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="地点" prop="location">
        <el-input v-model="form.location" maxlength="100" placeholder="例如：博学楼 A101" />
      </el-form-item>

      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="开始时间" prop="startTime">
            <el-date-picker
              v-model="form.startTime"
              type="datetime"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="选择开始时间"
              style="width: 100%"
            />
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="结束时间" prop="endTime">
            <el-date-picker
              v-model="form.endTime"
              type="datetime"
              value-format="YYYY-MM-DD HH:mm:ss"
              placeholder="选择结束时间"
              style="width: 100%"
            />
          </el-form-item>
        </el-col>
      </el-row>

      <el-row :gutter="12">
        <el-col :span="12">
          <el-form-item label="分类" prop="categoryId">
            <!-- 分类是字典数据，由 GET /categories 提供。留空 = 未分类，
                 不另外造一个「未分类」选项，因为"不选"本身就是这个含义 -->
            <el-select
              v-model="form.categoryId"
              placeholder="选填，留空为未分类"
              clearable
              filterable
              style="width: 100%"
            >
              <el-option
                v-for="item in categories"
                :key="item.id"
                :label="`${item.name}（${item.code}）`"
                :value="String(item.id)"
              />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="12">
          <el-form-item label="名额" prop="capacity">
            <el-input-number v-model="form.capacity" :min="0" :max="10000" :step="10" />
          </el-form-item>
        </el-col>
      </el-row>
      <div class="capacity-hint">
        名额填 0 表示不限；名额满后学生报名会自动进入候补队列
      </div>

      <el-form-item label="封面图" prop="coverUrl">
        <el-input v-model="form.coverUrl" maxlength="255" placeholder="选填，图片 URL" />
      </el-form-item>

      <el-form-item label="简介" prop="description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="4"
          maxlength="2000"
          show-word-limit
          placeholder="选填，讲座内容简介"
        />
      </el-form-item>

      <!-- 只在新建时出现：避免"新建完还得回列表再点一次发布" -->
      <el-form-item v-if="mode === 'create'" label="立即发布">
        <el-switch v-model="publishAfterCreate" />
        <span class="hint">开启后创建成功即发布，学生可见并自动生成签到码</span>
      </el-form-item>
    </el-form>
  </FormDialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import FormDialog from '@/components/FormDialog.vue'
import {
  LECTURE_STATUS,
  changeLectureStatus,
  createLecture,
  updateLecture
} from '@/api/lecture'
import { getCategoryList, UNCATEGORIZED_ID } from '@/api/category'

/**
 * 讲座新建 / 编辑表单（owner: zjx）
 *
 * 做成弹窗而不是独立页面，理由：
 *  1. 列表页是唯一入口，编辑完必须回到列表看到结果，独立页面要额外处理"返回后刷新"；
 *  2. 新建与编辑的字段完全相同，独立两页会复制一份表单与校验规则。
 *
 * 两个易错点已在这里统一处理：
 *  - el-date-picker 必须设 value-format="YYYY-MM-DD HH:mm:ss"，否则吐出 Date 对象，
 *    序列化成 ISO 的 `...T...Z`，后端 LocalDateTime 反序列化失败报 40001；
 *  - 编辑走 PUT 且后端语义是「null 不修改、空串才清空」，所以可选字段统一传空串
 *    而不是 null，用户在界面上删掉的内容才不会"删不掉"。
 */

const props = defineProps({
  /** v-model：弹窗显隐 */
  modelValue: { type: Boolean, default: false },
  /** create | edit */
  mode: { type: String, default: 'create' },
  /** 编辑时传入当前行数据，id 必填 */
  lecture: { type: Object, default: null }
})

const emit = defineEmits(['update:modelValue', 'success'])

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const formRef = ref(null)
const submitting = ref(false)
const publishAfterCreate = ref(false)

/**
 * 分类字典。表单里是下拉，选项来自接口而不是写死字面量——
 * 管理员新增分类后刷新即可看到，不用改代码再发版。
 *
 * 只加载一次（首次打开弹窗时），字典只有个位数行，没必要每次开窗都请求。
 */
const categories = ref([])
const categoriesLoaded = ref(false)

const ensureCategories = async () => {
  if (categoriesLoaded.value) return
  try {
    categories.value = (await getCategoryList()) || []
    categoriesLoaded.value = true
  } catch {
    // 拿不到分类不阻塞建讲座：分类可为空，属于可选信息
    categories.value = []
  }
}

const blankForm = () => ({
  title: '',
  speaker: '',
  speakerTitle: '',
  categoryId: null,
  location: '',
  startTime: '',
  endTime: '',
  capacity: 0,
  coverUrl: '',
  description: ''
})

const form = reactive(blankForm())

const validateEndTime = (rule, value, callback) => {
  if (!value) {
    callback(new Error('请选择结束时间'))
    return
  }
  if (form.startTime && value <= form.startTime) {
    // 字符串比较在这里是安全的：格式固定为 yyyy-MM-dd HH:mm:ss，字典序即时间序
    callback(new Error('结束时间必须晚于开始时间'))
    return
  }
  callback()
}

const rules = {
  title: [{ required: true, message: '请输入讲座标题', trigger: 'blur' }],
  speaker: [{ required: true, message: '请输入主讲人', trigger: 'blur' }],
  location: [{ required: true, message: '请输入地点', trigger: 'blur' }],
  startTime: [{ required: true, message: '请选择开始时间', trigger: 'change' }],
  endTime: [{ required: true, validator: validateEndTime, trigger: 'change' }],
  capacity: [{ type: 'number', min: 0, message: '名额不能为负数', trigger: 'change' }]
}

/** 打开弹窗时按模式灌数据。用 watch 而不是 computed，因为表单需要可编辑的副本 */
watch(
  () => props.modelValue,
  (open) => {
    if (!open) return
    publishAfterCreate.value = false
    ensureCategories()
    Object.assign(form, blankForm())
    if (props.mode === 'edit' && props.lecture) {
      Object.assign(form, {
        title: props.lecture.title || '',
        speaker: props.lecture.speaker || '',
        speakerTitle: props.lecture.speakerTitle || '',
        // categoryId 是 Long，后端序列化成字符串；option 的 value 也是字符串，直接对齐
        categoryId: props.lecture.categoryId ? String(props.lecture.categoryId) : null,
        location: props.lecture.location || '',
        startTime: props.lecture.startTime || '',
        endTime: props.lecture.endTime || '',
        capacity: Number(props.lecture.capacity ?? 0),
        coverUrl: props.lecture.coverUrl || '',
        description: props.lecture.description || ''
      })
    }
    // 等 DOM 就绪再清掉上一次的校验红字
    requestAnimationFrame(() => formRef.value?.clearValidate())
  }
)

/** 关闭后重置，避免"关掉再打开还是上次的数据" */
const reset = () => {
  Object.assign(form, blankForm())
  formRef.value?.clearValidate()
}

const buildPayload = () => {
  // 分类的三种取值必须分清，混了会出两种不同的 bug：
  //  - create + 未选 → null（不写分类，落库为未分类）
  //  - edit  + 未选 → 0（后端约定 0 = 清空分类；若传 null 会被当成"不修改"，
  //    用户清空下拉再保存会毫无变化，是典型的"点了没反应"）
  //  - 选了分类     → String(id)（后端的 Long 序列化为字符串，option 的 value 也是字符串）
  let categoryId = null
  if (form.categoryId) {
    categoryId = String(form.categoryId)
  } else if (props.mode === 'edit') {
    categoryId = UNCATEGORIZED_ID
  }
  return {
    title: form.title.trim(),
    speaker: form.speaker.trim(),
    speakerTitle: form.speakerTitle.trim(),
    categoryId,
    location: form.location.trim(),
    startTime: form.startTime,
    endTime: form.endTime,
    capacity: Number(form.capacity) || 0,
    coverUrl: form.coverUrl.trim(),
    description: form.description
  }
}

const submit = async () => {
  if (submitting.value) return
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return

  submitting.value = true
  try {
    const payload = buildPayload()
    if (props.mode === 'create') {
      const created = await createLecture(payload)
      // 「创建 + 发布」是两次调用，第二次失败不能连带否定第一次：
      // 草稿已经真实落库了，此时必须告诉用户"东西在，但没发布"
      if (publishAfterCreate.value && created?.id) {
        try {
          await changeLectureStatus(created.id, LECTURE_STATUS.PUBLISHED.code)
          ElMessage.success('已创建并发布')
        } catch (e) {
          ElMessage.warning(
            `已保存为草稿，但发布失败：${e?.message || '未知原因'}，请在列表中重新发布`
          )
        }
      } else {
        ElMessage.success('已创建，当前为草稿状态')
      }
    } else {
      await updateLecture(props.lecture.id, payload)
      ElMessage.success('已保存')
    }
    emit('success')
  } catch (e) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.hint {
  margin-left: 10px;
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
}

/* 名额说明单独一行并左缩进对齐 label，避免挤在输入框右侧把表单撑宽 */
.capacity-hint {
  margin: -12px 0 14px 104px;
  font-size: 12px;
  color: #909399;
  line-height: 1.4;
}
</style>
