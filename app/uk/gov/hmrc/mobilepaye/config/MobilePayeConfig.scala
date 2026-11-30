/*
 * Copyright 2023 HM Revenue & Customs
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package uk.gov.hmrc.mobilepaye.config
import javax.inject.Inject
import play.api.Configuration

import java.time.Duration

case class MobilePayeConfig @Inject() (configuration: Configuration) {

  val internalAuthResourceType: String = configuration.get[String]("microservice.services.internal-auth.resource-type")
  val mongoTtl: Long = configuration.get[Long]("mongodb.ttlSecond")
  val ninoHashKey: String = configuration.get[String]("mongodb.hashKey")
  val deceasedStatusCacheTtl: Duration = configuration.get[Duration]("mongodb.deceasedStatusCache.ttl")
  val deceasedStatusCacheEnabled: Boolean = configuration.get[Boolean]("mongodb.deceasedStatusCache.enabled")

}
