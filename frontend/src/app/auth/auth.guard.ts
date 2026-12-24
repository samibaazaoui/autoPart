import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

// Pages protégées : il faut être connecté
export const authGuard: CanActivateFn = () =>
  inject(AuthService).token ? true : inject(Router).createUrlTree(['/login']);

// Login / register : inutiles si déjà connecté
export const guestGuard: CanActivateFn = () =>
  inject(AuthService).token ? inject(Router).createUrlTree(['/home']) : true;