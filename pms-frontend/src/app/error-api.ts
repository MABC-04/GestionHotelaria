import { HttpErrorResponse } from '@angular/common/http';

export interface ErrorApi {
  codigo?: string;
  mensaje?: string;
  campos?: Record<string, string>;
}

/** Convierte el contrato de error HTTP en un mensaje breve y seguro para la interfaz. */
export function mensajeErrorApi(error: unknown, alternativa: string): string {
  if (!(error instanceof HttpErrorResponse)) return alternativa;
  const detalle = error.error as ErrorApi | null;
  const mensaje = detalle?.mensaje?.trim();
  if (mensaje) return mensaje;
  const primerCampo = detalle?.campos ? Object.values(detalle.campos).find((valor) => valor.trim()) : undefined;
  if (primerCampo) return primerCampo;
  if (error.status === 0) return 'No fue posible comunicarse con el servidor. Puedes volver a intentarlo.';
  const porEstado: Record<number, string> = {
    400: 'Revisa los datos enviados.',
    401: 'Tu sesión no es válida. Vuelve a iniciar sesión.',
    403: 'No tienes permiso para realizar esta acción.',
    404: 'El recurso solicitado ya no está disponible.',
    409: 'La operación entra en conflicto con el estado actual.',
  };
  return porEstado[error.status] ?? alternativa;
}
