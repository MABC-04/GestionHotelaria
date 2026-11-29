import { HttpErrorResponse } from '@angular/common/http';

import { mensajeErrorApi } from './error-api';

describe('mensajeErrorApi', () => {
  const casos: Array<[number, string]> = [
    [400, 'Revisa los datos enviados.'],
    [401, 'Tu sesión no es válida. Vuelve a iniciar sesión.'],
    [403, 'No tienes permiso para realizar esta acción.'],
    [404, 'El recurso solicitado ya no está disponible.'],
    [409, 'La operación entra en conflicto con el estado actual.'],
    [0, 'No fue posible comunicarse con el servidor. Puedes volver a intentarlo.'],
  ];

  it.each(casos)('traduce el estado %i sin filtrar detalles técnicos', (status, esperado) => {
    const error = new HttpErrorResponse({ status, error: null });
    expect(mensajeErrorApi(error, 'Alternativa')).toBe(esperado);
  });

  it('prioriza el mensaje y después el primer error de campo del contrato', () => {
    const mensaje = new HttpErrorResponse({ status: 400, error: { mensaje: ' Regla de negocio ' } });
    const campo = new HttpErrorResponse({
      status: 400,
      error: { campos: { monto: '', concepto: 'Concepto obligatorio' } },
    });
    expect(mensajeErrorApi(mensaje, 'Alternativa')).toBe('Regla de negocio');
    expect(mensajeErrorApi(campo, 'Alternativa')).toBe('Concepto obligatorio');
  });
});
