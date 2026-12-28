(ns sys-loader.logging
  (:require [clojure.tools.logging :as log]
            [clojure.tools.logging.impl :as log-impl])
  (:import [javax.sql DataSource]
           [org.apache.logging.log4j Level]
           [org.apache.logging.log4j.core LoggerContext]
           [org.apache.logging.slf4j Log4jLogger]
           [org.apache.logging.log4j.core.appender.db.jdbc
            AbstractConnectionSource ColumnConfig JdbcAppender]
           [org.apache.logging.log4j.core.layout PatternLayout]))

(defn log4j2-ddl [run-ddl]
  (run-ddl "log4j2"))

(defn log4j2-app-name-ddl [run-ddl]
  (run-ddl "log4j2-app-name"))

(defn log4j2-thread-name-ddl [run-ddl]
  (run-ddl "log4j2-thread-name"))

(defn- pattern-layout [config pattern]
  (-> (PatternLayout/newBuilder)
      (.withConfiguration config)
      (.withPattern pattern)
      (.build)))

(defn- pattern-column [config name pattern]
  (-> (ColumnConfig/newBuilder)
      (.setConfiguration config)
      (.setName name)
      (.setPattern pattern)
      (.build)))

(defn- timestamp-column [config name]
  (-> (ColumnConfig/newBuilder)
      (.setConfiguration config)
      (.setName name)
      (.setEventTimestamp true)
      (.build)))

(defn- logging-context []
  (let [logger (log-impl/get-logger log/*logger-factory* 'sys-loader.logging)]
    (when-not (instance? Log4jLogger logger)
      (throw (ex-info "Expected Log4j SLF4J logger"
                      {:logger-class (class logger)})))
    ;; tools.logging caches SLF4J loggers against a class-loader-selected context.
    (let [field (.getDeclaredField Log4jLogger "logger")]
      (.setAccessible field true)
      (.getContext ^org.apache.logging.log4j.core.Logger
                   (.get field logger)))))

(defn- install-jdbc-appender! [^DataSource ds]
  (let [^LoggerContext context (logging-context)
        config (.getConfiguration context)
        root (.getRootLogger config)
        connection-source
        (proxy [AbstractConnectionSource] []
          (getConnection []
            (.getConnection ds))
          (toString []
            "sys-loader H2 datasource"))
        columns
        [(pattern-column config "ID" "%u")
         (timestamp-column config "DATE_TIME")
         (pattern-column config "APP_NAME"
                         "${sys:sys-loader.application-name:-unknown}")
         (pattern-column config "THREAD_NAME" "%t")
         (pattern-column config "CLASS" "%logger")
         (pattern-column config "LEVEL" "%level")
         (pattern-column config "MESSAGE" "%message")
         (pattern-column config "EXCEPTION" "%ex{full}")]
        appender
        (-> (JdbcAppender/newBuilder)
            (.setName "databaseAppender")
            (.setTableName "sys_loader.EVENT_LOGS")
            (.setConnectionSource connection-source)
            (.setColumnConfigs (into-array ColumnConfig columns))
            (.setLayout (pattern-layout config "%m%n"))
            (.setIgnoreExceptions true)
            (.build))]
    (when-not appender
      (throw (ex-info "Could not create Log4j JDBC appender" {})))
    (.addAppender config appender)
    (.start appender)
    (.addAppender root appender nil nil)
    (.setLevel root Level/INFO)
    (.updateLoggers context)))

(defn init [state]
  (let [migrate (-> :sys/migrations state)
        ds (-> :sys/db state :data-source)]
    (migrate #'log4j2-ddl
             #'log4j2-app-name-ddl
             #'log4j2-thread-name-ddl)
    (install-jdbc-appender! ds)
    (log/info "Logging Initialized")
    #()))

(comment
  *e
  (require '[sys-loader.db :refer [mk-datasource]])

  (def ds (mk-datasource))

  (log/info "Hello!--")

  (time (log/info "Hello3"))

  ;;
  )