/* Modified: part of reportportal-telegram-reports, based on plugin-telegram 1.1.0 by EPAM Systems. */
const path = require('path');
const CopyPlugin = require('copy-webpack-plugin');
const ModuleFederationPlugin = require('webpack/lib/container/ModuleFederationPlugin');
const pjson = require('./package.json');
const ESLintWebpackPlugin = require('eslint-webpack-plugin');
const pluginName = pjson.name;

const config = {
  entry: path.resolve(__dirname, './src'),
  output: {
    path: path.resolve(__dirname, 'build/public'),
    filename: '[name].app.[contenthash:8].js',
    publicPath: 'auto',
    clean: true,
  },
  module: {
    rules: [
      {
        test: /\.tsx?$/,
        use: 'ts-loader',
        exclude: /node_modules/,
      },
      {
        test: /\.scss$/,
        exclude: /node_modules/,
        use: [
          'style-loader',
          {
            loader: 'css-loader',
            options: {
              modules: {
                localIdentName: `${pluginName}_[name]__[local]--[hash:base64:5]`,
              },
            },
          },
          'sass-loader',
        ],
      },
      {
        resourceQuery: /raw/,
        type: 'asset/source',
      },
    ],
  },
  resolve: {
    extensions: ['.ts', '.tsx', '.js'],
  },
  plugins: [
    new ESLintWebpackPlugin({
      context: './src',
      extensions: ['.ts', '.tsx'],
      threads: true,
    }),
    new ModuleFederationPlugin({
      name: 'telegram_plugin',
      filename: `remoteEntity.js`,
      shared: {
        react: {
          import: 'react',
          shareKey: 'react',
          shareScope: 'default',
          singleton: true,
          requiredVersion: pjson.dependencies['react'],
        },
        'react-dom': {
          singleton: true,
          requiredVersion: pjson.dependencies['react-dom'],
        },
      },
      exposes: {
        './settings': './src/components/settings',
        './launchReport': './src/components/launchReport',
        './pluginAuthor': './src/components/pluginAuthor',
      },
    }),
    new CopyPlugin({
      patterns: [
        { from: path.resolve(__dirname, './src/metadata.json') },
        { from: path.resolve(__dirname, './src/plugin-icon.svg') },
      ],
    }),
  ],
};

module.exports = config;
