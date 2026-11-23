# Serve o build do frontend copiado da demo no VPS (19/11/2026).
# O código-fonte TypeScript desse build não estava no VPS (sem sourcemaps).
FROM nginx:1.27-alpine
COPY browser /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf

# O build foi gerado com <base href="/demo/vigiasus/">. Localmente o app é
# servido na raiz; use --build-arg BASE_HREF=/demo/vigiasus/ para o VPS.
ARG BASE_HREF=/
RUN sed -i "s|<base href=\"[^\"]*\">|<base href=\"${BASE_HREF}\">|" /usr/share/nginx/html/index.html
