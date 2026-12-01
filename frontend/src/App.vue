<template>
  <router-view v-slot="{ Component }">
    <transition name="fade" mode="out-in">
      <component :is="Component" />
    </transition>
  </router-view>
</template>

<script setup>
// 根组件只负责渲染路由出口。布局（侧边栏 / 顶栏）在 layout/MainLayout.vue 里，
// 登录页不需要侧边栏，所以不能用"根组件套布局"的写法。
</script>

<style>
.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.15s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
