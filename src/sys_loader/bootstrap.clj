(ns sys-loader.bootstrap
  (:require [sys-loader.db :as db]
            [sys-loader.migrations :as migration]
            [sys-loader.logging :as logging] 
            [sys-loader.module :refer [load-modules-in-order!]]
            [clojure.tools.logging :as log]))

(def boot
  (delay 
    (let [h2-db  {:sys/db (db/init {})}
          mig-fn {:sys/migrations (migration/init h2-db)}
          log-fn {:sys/logging (logging/init (merge h2-db mig-fn))}
          _      (log/infof  "H2 Database Version %s" 
                             (db/h2-version (-> :sys/db h2-db :data-source)))]
      (merge h2-db mig-fn log-fn))))


(def sys-state
  "The state of the system. This is a map of all modules that have been loaded.
   The keys are the module's keyword name as defined in each module.edn file found
   on the classpath."
  (delay (load-modules-in-order! @boot)))

(defn create-ds [] 
  (->  @boot
       :sys/db
       :data-source))


(comment

  (-> (Throwable.) .getStackTrace seq)
    ;;
  )

