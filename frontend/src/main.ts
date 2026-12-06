import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';
import { loadConfig } from './app/core/config';

loadConfig().then(() => bootstrapApplication(App, appConfig).catch((err) => console.error(err)));
