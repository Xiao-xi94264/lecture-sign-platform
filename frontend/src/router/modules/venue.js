/**
 * 场地 / 座位 / 路线路由（本次新增）。
 *
 * 三个页面挂在同一个菜单分组「场地与座位」下，但可见角色不同：
 * - 场地管理：仅管理员（场地容量、座位图布局是全校长远资产，不该由某个主办方随意改）
 * - 选座位：学生 + 管理员（主办方要安排场地走「发起讲座」里的场地选择）
 * - 场地路线：三种角色都能进（安全信息必须人人可见，也是主办方唯一的场地类入口）
 *
 * 菜单由 MainLayout 按 meta.title / meta.group / meta.roles 自动生成，
 * 所以这里加一项就等于加一个菜单，不需要改布局文件。
 */
export default [
  {
    path: 'venues',
    name: 'VenueList',
    component: () => import('@/views/venue/VenueList.vue'),
    meta: { title: '场地管理', group: '场地与座位', icon: 'OfficeBuilding', roles: [3] }
  },
  {
    // 管理员没有"选座位"这回事（他没有报名单，选了也没意义），
    // 但排座、占座、检修是管理视角必须能看的，所以单独给一个只读页。
    path: 'venue-seats',
    name: 'SeatViewer',
    component: () => import('@/views/venue/SeatViewer.vue'),
    meta: { title: '座位查看', group: '场地与座位', icon: 'View', roles: [3] }
  },
  {
    path: 'seats',
    name: 'SeatPicker',
    component: () => import('@/views/venue/SeatPicker.vue'),
    // 只给学生：管理员改看「座位查看」，主办方在发起讲座时挑场地
    meta: { title: '选座位', group: '场地与座位', icon: 'Grid', roles: [1] }
  },
  {
    path: 'routes',
    name: 'VenueGuide',
    component: () => import('@/views/venue/VenueGuide.vue'),
    meta: { title: '场地路线', group: '场地与座位', icon: 'Guide', roles: [1, 2, 3] }
  }
]
