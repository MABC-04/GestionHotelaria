import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';

import { AuthService } from './auth.service';

/** Añade el JWT a todas las peticiones de la API. */
export const authInterceptor: HttpInterceptorFn = (peticion, siguiente) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  const token = auth.sesion()?.token;
  const autorizada = token ? peticion.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : peticion;
  return siguiente(autorizada).pipe(
    catchError((error: unknown) => {
      if (peticion.url.startsWith('/api/') && error instanceof HttpErrorResponse && error.status === 401) {
        auth.logout();
        if (router.url !== '/login') void router.navigate(['/login']);
      }
      return throwError(() => error);
    }),
  );
};
