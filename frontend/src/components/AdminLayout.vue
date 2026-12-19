<script setup lang="ts">
import { ref, watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import SideNav from './SideNav.vue'
import AppIcon from './AppIcon.vue'

const route = useRoute()
const drawerOpen = ref(false)

watch(() => route.fullPath, () => {
  drawerOpen.value = false
})
</script>

<template>
  <a class="skip-link" href="#main-content">跳到主要内容</a>
  <div class="shell">
    <aside class="sidebar">
      <SideNav />
    </aside>

    <header class="mobile-bar">
      <button type="button" class="icon-button" aria-label="打开导航菜单" @click="drawerOpen = true">
        <AppIcon name="menu" :size="22" />
      </button>
      <span class="mobile-brand">AI 中心</span>
      <span class="mobile-user">{{ $route.meta.title }}</span>
    </header>

    <el-drawer v-model="drawerOpen" direction="ltr" size="264px" :with-header="false" class="nav-drawer">
      <SideNav @navigate="drawerOpen = false" />
    </el-drawer>

    <div class="main-col">
      <main id="main-content" class="main" tabindex="-1">
        <RouterView v-slot="{ Component }">
          <Transition name="page" mode="out-in">
            <component :is="Component" :key="route.fullPath" />
          </Transition>
        </RouterView>
      </main>
    </div>
  </div>
</template>
