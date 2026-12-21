FROM python:3.12-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PIP_DISABLE_PIP_VERSION_CHECK=1 \
    ROOT_PATH="" \
    WORKERS=2

WORKDIR /app

COPY requirements.txt .
RUN pip install -r requirements.txt

COPY . .

# Non-root user; /data holds media (public) and private (student cards) — mounted as a volume.
RUN useradd --create-home --uid 10001 app \
    && mkdir -p /data/media /data/private \
    && chown -R app:app /data /app

USER app
EXPOSE 8000

# Create the schema once before the workers start (avoids two workers racing on CREATE TABLE),
# then run the API. ROOT_PATH is the public path prefix (e.g. /yonimda behind nginx).
CMD ["sh", "-c", "python -m app.seed --schema-only && exec uvicorn app.main:app --host 0.0.0.0 --port 8000 --proxy-headers --forwarded-allow-ips='*' --workers \"${WORKERS}\" --root-path \"${ROOT_PATH}\""]
