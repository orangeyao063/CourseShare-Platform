<template>
  <router-view v-slot="{ Component }">
    <transition name="view" mode="out-in">
      <component :is="Component" />
    </transition>
  </router-view>
</template>

<script setup>
// 根组件仅作为路由出口；登录页与控制台布局由路由决定。
</script>
