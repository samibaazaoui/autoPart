
import type { Routes } from '@angular/router';

import { authGuard, guestGuard } from './auth/auth';
import { LoginPage } from './auth/login.page';
import { RegisterPage } from './auth/register.page';


export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [guestGuard] },
  { path: 'register', component: RegisterPage, canActivate: [guestGuard] },
  {
    path: '',
    canActivate: [authGuard],
    loadChildren: () => import('./tabs/tabs.routes').then((m) => m.routes),
  },
];