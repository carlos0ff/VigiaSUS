# Reconstruído a partir do histórico da imagem vigiasus-demo-intelligence (VPS, 19/11/2026).
FROM python:3.13-slim

WORKDIR /app
COPY requirements.txt constraints.txt ./
RUN pip install --no-cache-dir -r requirements.txt -c constraints.txt \
 && useradd --system --uid 10240 auditor \
 && mkdir /data && chown auditor /data
COPY *.py ./
COPY static ./static

USER auditor
ENV INTELLIGENCE_DB=/data/intelligence.sqlite
ENV INTELLIGENCE_REGISTROS_AUTOMATICO=1 INTELLIGENCE_NACIONAL_AUTOMATICO=1 INTELLIGENCE_IA_WORKER=1 INTELLIGENCE_COLETA_AUTOMATICA=1
EXPOSE 8091
CMD ["gunicorn", "--bind", "0.0.0.0:8091", "--workers", "2", "--threads", "4", "--timeout", "240", "app:application"]
