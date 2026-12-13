import js from '@eslint/js'
import pluginVue from 'eslint-plugin-vue'
import tseslint from 'typescript-eslint'
import globals from 'globals'

/**
 * 规则取舍：先用官方推荐集，把「和现有代码风格打架但无实质风险」的规则关掉，
 * 目标是 0 error。后续收紧时只改这里，不要在每个文件上写 eslint-disable。
 */
export default tseslint.config(
  {
    ignores: ['dist/**', 'node_modules/**', 'public/**', 'coverage/**']
  },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...pluginVue.configs['flat/recommended'],
  {
    files: ['**/*.{ts,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.es2021,
        // vite define 注入的构建版本号（来源 package.json）
        __APP_VERSION__: 'readonly'
      },
      parserOptions: {
        parser: tseslint.parser
      }
    },
    rules: {
      // 单文件组件文件名就是「页面」，不强制多词
      'vue/multi-word-component-names': 'off',
      // 模板属性的换行/顺序属排版偏好，交给编辑器
      'vue/max-attributes-per-line': 'off',
      'vue/singleline-html-element-content-newline': 'off',
      'vue/html-self-closing': 'off',
      'vue/html-indent': 'off',
      'vue/html-closing-bracket-newline': 'off',
      'vue/attributes-order': 'off',
      'vue/first-attribute-linebreak': 'off',
      // 允许显式 any（接口返回的宽松 JSON 时有可读性优势）
      '@typescript-eslint/no-explicit-any': 'off',
      // 未使用变量交给 no-unused-vars 的 TS 版本，但要允许下划线占位
      '@typescript-eslint/no-unused-vars': ['error', { argsIgnorePattern: '^_', varsIgnorePattern: '^_' }],
      'no-console': ['warn', { allow: ['warn', 'error'] }]
    }
  },
  {
    files: ['**/*.test.ts', 'vitest.setup.ts'],
    languageOptions: {
      globals: {
        ...globals.node
      }
    }
  }
)