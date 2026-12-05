import js from '@eslint/js'
import { defineConfig, globalIgnores } from 'eslint/config'
import { configs as airbnb, plugins as airbnbPlugins } from 'eslint-config-airbnb-extended'
import eslintConfigPrettier from 'eslint-config-prettier'
import globals from 'globals'

export default defineConfig([
  globalIgnores(['dist/**', 'node_modules/**']),
  js.configs.recommended,
  airbnbPlugins.stylistic,
  airbnbPlugins.importX,
  airbnbPlugins.react,
  airbnbPlugins.reactA11y,
  airbnbPlugins.reactHooks,
  ...airbnb.base.recommended,
  ...airbnb.react.recommended,
  {
    name: 'networth/browser-source',
    files: ['src/**/*.{js,jsx}'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: { ...globals.browser },
      parserOptions: { ecmaVersion: 'latest', ecmaFeatures: { jsx: true } },
    },
    rules: {
      // React 17+ injects the JSX runtime automatically; the classic
      // `React` global is neither imported nor required.
      'react/react-in-jsx-scope': 'off',
      'react/jsx-uses-react': 'off',
      // This project is plain JavaScript and does not use runtime PropTypes.
      'react/prop-types': 'off',
      'react/require-default-props': 'off',
      'react/no-unused-prop-types': 'off',
      // Data-loading hooks intentionally synchronise state from effects.
      'react-hooks/set-state-in-effect': 'off',
      // Native alert/confirm are this app's lightweight notification UX.
      'no-alert': 'off',
      // Only diagnostics-level console output is used (error logging in
      // catch blocks); keep warnings for stray debug logging.
      'no-console': ['warn', { allow: ['error', 'warn'] }],
      // Nested ternaries are used heavily inside JSX expressions; the
      // readability benefit here does not justify rewriting the markup.
      'no-nested-ternary': 'off',
      // Named exports are the convention for these single-purpose hooks.
      'import-x/prefer-default-export': 'off',
      // Allow either a wrapping control or a matching htmlFor, which is the
      // practical rule for this markup.
      'jsx-a11y/label-has-associated-control': ['error', { assert: 'either', depth: 3 }],
    },
  },
  {
    name: 'networth/node-config',
    files: ['vite.config.js', 'eslint.config.js'],
    languageOptions: {
      ecmaVersion: 'latest',
      sourceType: 'module',
      globals: { ...globals.node },
      parserOptions: { ecmaVersion: 'latest' },
    },
  },
  eslintConfigPrettier,
])
