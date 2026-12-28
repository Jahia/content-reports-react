import {stdout} from 'node:process';
import {defineConfig} from 'cypress';
import {registerPlugins} from '@jahia/cypress/dist/plugins/registerPlugins';

export default defineConfig({
    screenshotsFolder: './results/screenshots',
    videosFolder: './results/videos',
    downloadsFolder: './results/downloads',
    viewportWidth: 1366,
    viewportHeight: 900,
    defaultCommandTimeout: 15000,
    e2e: {
        baseUrl: 'http://localhost:8080',
        setupNodeEvents(on, config) {
            registerPlugins(on, config);
            on('task', {
                log(message: string) {
                    stdout.write(`${message}\n`);
                    return null;
                }
            });
            return config;
        }
    }
});
