import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '@/stores/user'

/**
 * 路由汇总 + 全局守卫。<b>本文件由 zjx 独占维护。</b>
 *
 * <p><b>为什么业务路由不写在这里？</b></p>
 * <p>三个人都要加自己的页面，如果都往这个文件里塞，合并时必然冲突。
 * 所以业务路由按业务域拆到 {@code router/modules/*.js}，
 * 这里用 {@code import.meta.glob} 自动汇总。<b>新增页面只需要在
 * {@code modules/} 下你自己的文件里加一项，不要改本文件。</b></p>
 *
 * <p>模块文件的格式（默认导出数组，元素是 MainLayout 的 children）：</p>
 * <pre>
 * export default [
 *   {
 *     path: 'lecture/list',                 // 相对路径，不要以 / 开头
 *     name: 'LectureList',
 *     component: () =&gt; import('@/views/lecture/LectureList.vue'),
 *     meta: { title: '讲座列表', group: '讲座', roles: [1, 2, 3] }
 *   }
 * ]
 * </pre>
 *
 * <p>meta 字段约定：{@code title} 菜单名（必填，没有就不会出现在菜单）；
 * {@code group} 菜单分组（同组归在一起）；{@code roles} 可见角色码，与后端
 * {@code Role} 枚举一致（1 学生 / 2 主办方 / 3 管理员），不写表示所有角色可见；
 * {@code hidden: true} 表示不进菜单但可访问（详情页用）。</p>
 *
 * <p>菜单由 {@code layout/MainLayout.vue} 直接读本路由表生成，
 * 所以加完路由页面自动出现在侧边栏，不需要再改别的文件。</p>
 */

/** 业务路由：各人在自己的 modules/<域>.js 里写，这里自动收集 */
const businessRoutes = Object.values(
  import.meta.glob('./modules/*.js', { eager: true })
).flatMap((mod) => mod.default || [])

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录', public: true }
  },
  {
    path: '/',
    component: () => import('@/layout/MainLayout.vue'),
    redirect: '/home',
    children: [
      {
        path: 'home',
        name: 'Home',
        component: () => import('@/views/Home.vue'),
        meta: { title: '工作台', group: '概览', roles: [1, 2, 3] }
      },
      ...businessRoutes
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/NotFound.vue'),
    meta: { title: '页面不存在', public: true }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

const WHITE_LIST = ['/login']

router.beforeEach((to, from, next) => {
  document.title = to.meta?.title
    ? `${to.meta.title} · 讲座签到与反馈平台`
    : '讲座签到与反馈平台'

  const userStore = useUserStore()
  const isPublic = to.meta?.public || WHITE_LIST.includes(to.path)

  if (!userStore.token && !isPublic) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }

  if (userStore.token && to.path === '/login') {
    next({ path: '/home' })
    return
  }

  // 角色校验：meta.roles 是角色码数组（1 学生 / 2 主办方 / 3 管理员）
  const allowRoles = to.meta?.roles
  if (allowRoles && allowRoles.length) {
    const roleCode = Number(userStore.roleCode)
    if (!allowRoles.includes(roleCode)) {
      next({ path: '/home' })
      return
    }
  }

  next()
})

export default router
