module.exports = {
  root: true,
  env: { browser: true, es2022: true, node: true },
  globals: {
    uni: 'readonly',
    wx: 'readonly',
    getApp: 'readonly',
    getCurrentPages: 'readonly'
  },
  extends: [
    'eslint:recommended',
    'plugin:vue/vue3-essential',
    'plugin:@typescript-eslint/recommended',
    'prettier'
  ],
  parser: 'vue-eslint-parser',
  parserOptions: {
    parser: '@typescript-eslint/parser',
    ecmaVersion: 'latest',
    sourceType: 'module'
  },
  plugins: ['@typescript-eslint'],
  rules: {
    'no-empty': ['error', { allowEmptyCatch: true }],
    'no-constant-condition': ['error', { checkLoops: false }],
    'no-useless-escape': 'off',
    'vue/multi-word-component-names': 'off',
    // uni-app 的 <view> 会被当成组件；v-html 是渲染富文本的唯一方式，误报关掉
    'vue/no-v-text-v-html-on-component': 'off',
    '@typescript-eslint/no-explicit-any': 'off',
    '@typescript-eslint/no-unused-vars': ['warn', { argsIgnorePattern: '^_' }]
  },
  overrides: [
    {
      // uni-app 的 #ifdef / #ifndef 条件编译在源码里是两条 return，ESLint 会误判为不可达
      files: ['api/**/*.js', 'api/**/*.ts'],
      rules: { 'no-unreachable': 'off' }
    }
  ],
  ignorePatterns: ['node_modules/', 'dist/', 'unpackage/', 'static/']
}
