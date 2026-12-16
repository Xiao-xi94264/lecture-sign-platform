/**
 * 按人检索路由（owner: 本次改造）。
 *
 * 只给管理员：主办方的职责只有"我自己的讲座"，跨人查询（学号查参加）是全校口径的
 * 管理功能，摆在他菜单里只会让人误以为能查别人。学生同样不可见。
 */
export default [
  {
    path: 'query',
    name: 'DataQuery',
    component: () => import('@/views/query/DataQuery.vue'),
    meta: { title: '按人检索', group: '数据', icon: 'Search', roles: [3] }
  }
]
