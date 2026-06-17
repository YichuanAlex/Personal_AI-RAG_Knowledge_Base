import { VitePlugin } from '@electron-forge/plugin-vite';
import { MakerSquirrel } from '@electron-forge/maker-squirrel';
import { MakerDMG } from '@electron-forge/maker-dmg';
import { MakerAppImage } from '@reforged/maker-appimage';

// ── macOS signing/notarization: only enabled when env vars are present ──
// Without these env vars, Forge skips signing/notarization entirely and
// produces an unsigned .app (which works locally but triggers Gatekeeper
// "file is damaged" on other Macs).

const hasSignIdentity = !!process.env.APPLE_SIGN_IDENTITY_HASH;
const hasNotarizeCreds = !!process.env.APPLE_ID && !!process.env.APPLE_APP_SPECIFIC_PASSWORD && !!process.env.APPLE_TEAM_ID;

const config = {
  packagerConfig: {
    asar: true,
    extraResource: [
      './resources/backend',
      './resources/static',
      './resources/chatmsg',
    ],
    // macOS code signing: only when APPLE_SIGN_IDENTITY_HASH is set
    ...(hasSignIdentity ? {
      osxSign: {
        hardenedRuntime: true,
        entitlements: 'build/entitlements.mac.plist',
        entitlementsInherit: 'build/entitlements.mac.plist',
        identity: process.env.APPLE_SIGN_IDENTITY_HASH,
      },
    } : {}),
    // macOS notarization: only when all three Apple creds are set
    // Requires signing to be enabled first (notarization verifies a signed app)
    ...(hasSignIdentity && hasNotarizeCreds ? {
      osxNotarize: {
        appleId: process.env.APPLE_ID!,
        appleIdPassword: process.env.APPLE_APP_SPECIFIC_PASSWORD!,
        teamId: process.env.APPLE_TEAM_ID!,
      },
    } : {}),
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
