<script setup lang="ts">
// 全量注册时语言是 .use(ElementPlus, { locale: zhCn }) 一次性给的，
// 按需之后没有这层，改成在根组件上包 el-config-provider——
// 分页「共 N 条」、日期面板的中文都靠它。
import zhCn from 'element-plus/es/locale/lang/zh-cn'
</script>

<template>
  <el-config-provider :locale="zhCn">
    <router-view />
  </el-config-provider>
</template>