import { inject } from '@angular/core';
import { Router, type Routes, type UrlTree } from '@angular/router';

import { authGuard, guestGuard } from './auth/auth';
import { LoginPage } from './auth/login.page';
import { RegisterPage } from './auth/register.page';
import { VerificationService } from './auth/verification';

export const routes: Routes = [
  { path: 'login', component: LoginPage, canActivate: [guestGuard] },
  { path: 'register', component: RegisterPage, canActivate: [guestGuard] },
  {
     path: 'pieces/nouvelle',
     canActivate: [authGuard, async (): Promise<boolean | UrlTree> => {  const router = inject(Router);
  const verification = inject(VerificationService);
  return (await verification.canAnalyze()) || router.parseUrl('/tabs/tab2');
}],     loadComponent: () => import('./tab2/piece-new.page').then(m => m.PieceNewPage),
  },
 
  {
    path: '',
    canActivate: [authGuard],
    loadChildren: () => import('./tabs/tabs.routes').then((m) => m.routes),
  },
 
];