FROM node:20-alpine

WORKDIR /app

COPY package.json ./
RUN npm install --omit=dev

COPY server.js ./

RUN mkdir -p /app/data

ENV PORT=8080
ENV RELAY_STORE_FILE=/app/data/relay-store.json
EXPOSE 8080

CMD ["npm", "start"]
