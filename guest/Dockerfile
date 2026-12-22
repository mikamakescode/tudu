# TUDU's guest site (see docs/guest-site.md). Built from the top folder of the repository.
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build:guest

FROM python:3.13-slim
WORKDIR /site
ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    TUDU_GUEST_DATA=/data \
    TUDU_GUEST_STATIC=/site/static
COPY guest/requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt
COPY guest/guest_site.py ./
COPY --from=web /web/dist-guest ./static
VOLUME /data
EXPOSE 8000
CMD ["python", "guest_site.py"]
