FROM node:22-alpine

WORKDIR /app

COPY load-test.mjs /app/load-test.mjs

USER node

ENTRYPOINT ["node", "/app/load-test.mjs"]
