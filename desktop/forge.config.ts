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
    ],
  },
  rebuildConfig: {},
  makers: [
    new MakerSquirrel({
      name: 'AgentRT',
    }),
    new MakerDMG(),
    new MakerAppImage({
      name: 'AgentRT',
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
