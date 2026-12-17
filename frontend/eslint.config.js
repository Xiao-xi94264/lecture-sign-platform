import js from '@eslint/js'
import globals from 'globals'
import pluginVue from 'eslint-plugin-vue'

/**
 * ESLint 9 扁平配置。
 *
 * <p><b>为什么现在才加：</b>之前只靠"三个人约定写法"，没有可执行的检查——
 * 评审时"代码规范"这一项只能靠感觉。加了 eslint 之后，`npm run lint`
 * 就是可复现的判据，答辩现场可以直接跑。</p>
 *
 * <p><b>规则取"能拦住真问题、不制造噪音"的档位：</b></p>
 * <ul>
 *   <li>js.configs.recommended —— 未定义变量、重复声明、不可达代码这类硬错误；</li>
 *   <li>pluginVue flat/essential —— 少了 key、v-for 里改 props 这类 Vue 特有坑；</li>
 *   <li>不使用 flat/recommended：那一档强制属性排序、单文件组件命名等格式偏好，
 *       会和团队现有写法大面积冲突，改一遍反而增加合并冲突。</li>
 * </ul>
 *
 * <p>格式交给 Prettier（单引号、无分号、100 列），两者职责分开：
 * ESLint 管"会不会出错"，Prettier 管"长什么样"。</p>
 */
export default [
  {
    ignores: ['dist/**', 'node_modules/**', 'public/**']
  },
  js.configs.recommended,
  ...pluginVue.configs['flat/essential'],
  {
    files: ['**/*.{js,vue}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: {
        ...globals.browser,
        ...globals.node
      }
    },
    rules: {
      // 这三个是"写着别扭但完全合法"的写法，团队里已经在用，关掉避免无意义改动
      'vue/multi-word-component-names': 'off',
      'no-unused-vars': ['warn', { args: 'none', caughtErrors: 'none' }],
      'no-empty': ['error', { allowEmptyCatch: true }]
    }
  }
]