import { VitePlugin } from '@electron-forge/plugin-vite';
import { MakerSquirrel } from '@electron-forge/maker-squirrel';
import { MakerDMG } from '@electron-forge/maker-dmg';
import { MakerAppImage } from '@reforged/maker-appimage';

const config = {
  packagerConfig: {
    asar: true,
    extraResource: [
      './resources/backend',
      './resources/static',
      './resources/chatmsg',
    ],
    // macOS code signing (optional — only needed for production builds)
    osxSign: {
      hardenedRuntime: true,
      entitlements: 'build/entitlements.mac.plist',
      entitlementsInherit: 'build/entitlements.mac.plist',
      // Identity is optional; set APPLE_SIGN_IDENTITY_HASH env var for production signing
      identity: process.env.APPLE_SIGN_IDENTITY_HASH,
    },
  },
  rebuildConfig: {},
  makers: [
    new MakerSquirrel({
      name: 'AgentRT',
      // setupIcon requires an .ico file; placeholder until proper icons are created
      // setupIcon: 'build/icon.ico',
    }),
    new MakerDMG({
      name: 'AgentRT',
      contents: [
        { x: 130, y: 220, type: 'file', path: 'agentrt-desktop.app' },
        { x: 410, y: 220, type: 'link', path: '/Applications' },
        { x: 130, y: 90, type: 'position', path: '.background' },
        { x: 410, y: 90, type: 'position', path: '.VolumeIcon.icns' },
      ],
    }),
    new MakerAppImage({
      name: 'AgentRT',
      options: {
        categories: ['Utility'],
      },
    }),
  ],
  plugins: [
    new VitePlugin({
      build: [
        {
          entry: 'src/main.ts',
          config: 'vite.main.config.ts',
          target: 'main',
        },
        {
          entry: 'src/preload.ts',
          config: 'vite.preload.config.ts',
          target: 'preload',
        },
      ],
      renderer: [
        {
          name: 'main_window',
          config: 'vite.renderer.config.ts',
        },
      ],
    }),
  ],
};

export default config;
